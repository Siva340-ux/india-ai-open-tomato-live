package com.tomatolive.tomato_live_dispatch.controller;

import com.tomatolive.tomato_live_dispatch.domain.OrderStatus;
import com.tomatolive.tomato_live_dispatch.entity.DispatchOffer;
import com.tomatolive.tomato_live_dispatch.entity.FoodOrder;
import com.tomatolive.tomato_live_dispatch.entity.OrderEvent;
import com.tomatolive.tomato_live_dispatch.entity.RiderProfile;
import com.tomatolive.tomato_live_dispatch.repository.DispatchOfferRepository;
import com.tomatolive.tomato_live_dispatch.repository.FoodOrderRepository;
import com.tomatolive.tomato_live_dispatch.repository.OrderEventRepository;
import com.tomatolive.tomato_live_dispatch.repository.RestaurantProfileRepository;
import com.tomatolive.tomato_live_dispatch.repository.RiderProfileRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api")
public class DispatchController {

    private static final String GEO_KEY = "riders:locations";
    private static final Duration OFFER_TTL = Duration.ofSeconds(30);

    private final RiderProfileRepository riderRepository;
    private final RestaurantProfileRepository restaurantRepository;
    private final FoodOrderRepository orderRepository;
    private final DispatchOfferRepository offerRepository;
    private final OrderEventRepository orderEventRepository;
    private final StringRedisTemplate redisTemplate;

    public DispatchController(
            RiderProfileRepository riderRepository,
            RestaurantProfileRepository restaurantRepository,
            FoodOrderRepository orderRepository,
            DispatchOfferRepository offerRepository,
            OrderEventRepository orderEventRepository,
            StringRedisTemplate redisTemplate
    ) {
        this.riderRepository = riderRepository;
        this.restaurantRepository = restaurantRepository;
        this.orderRepository = orderRepository;
        this.offerRepository = offerRepository;
        this.orderEventRepository = orderEventRepository;
        this.redisTemplate = redisTemplate;
    }

    @PostMapping("/riders/location")
    @Transactional
    public ResponseEntity<DispatchActionResponse> updateLocation(
            @Valid @RequestBody LocationRequest req,
            Authentication auth
    ) {
        String riderId = requireActorId(auth, req.riderId());
        Instant now = Instant.now();

        RiderProfile profile = riderRepository.findById(riderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rider not found"));
        profile.setLastSeenAt(now);
        riderRepository.save(profile);

        try {
            redisTemplate.opsForGeo().add(GEO_KEY, new Point(req.lng(), req.lat()), riderId);
            redisTemplate.opsForValue().set("rider:alive:" + riderId, "1", Duration.ofSeconds(60));
        } catch (Exception ignored) {
            // Keep DB heartbeat working even if Redis is temporarily unreachable
        }

        return ResponseEntity.ok(new DispatchActionResponse(
                null,
                null,
                riderId,
                req.lat(),
                req.lng(),
                "UPDATED",
                now.toString()
        ));
    }

    @PostMapping("/dispatch/orders/{orderId}/fanout")
    @Transactional
    public ResponseEntity<FanoutResponse> fanoutOrder(
            @PathVariable String orderId,
            @RequestParam(defaultValue = "10") double radiusKm,
            @RequestParam(defaultValue = "5") int limit
    ) {
        FoodOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        if (order.getRiderId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Order already assigned");
        }

        var restaurant = restaurantRepository.findById(order.getRestaurantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Restaurant not found"));

        List<String> candidateRiderIds = findNearbyRiders(restaurant.getLat(), restaurant.getLng(), radiusKm, limit);
        Instant expiresAt = Instant.now().plus(OFFER_TTL);
        List<DispatchOffer> created = new ArrayList<>();

        for (String riderId : candidateRiderIds) {
            if (offerRepository.existsByOrderIdAndRiderId(orderId, riderId)) {
                continue;
            }
            RiderProfile rider = riderRepository.findById(riderId).orElse(null);
            if (rider == null || rider.getActiveOrders() >= rider.getCapacity()) {
                continue;
            }

            DispatchOffer offer = new DispatchOffer();
            offer.setOrderId(orderId);
            offer.setRiderId(riderId);
            offer.setStatus("PENDING");
            offer.setExpiresAt(expiresAt);
            created.add(offerRepository.save(offer));
        }

        recordEvent(orderId, "DISPATCH_FANOUT", "{\"offers\":" + created.size() + "}");
        return ResponseEntity.ok(new FanoutResponse(orderId, created.size(), created));
    }

    @GetMapping("/riders/offers")
    public ResponseEntity<List<DispatchOffer>> getPendingOffers(Authentication auth) {
        String riderId = requireActorId(auth, null);
        Instant now = Instant.now();

        List<DispatchOffer> offers = offerRepository.findByRiderIdAndStatus(riderId, "PENDING").stream()
                .filter(o -> o.getExpiresAt().isAfter(now))
                .toList();
        return ResponseEntity.ok(offers);
    }

    @PostMapping("/riders/offers/{offerId}/accept")
    @Transactional
    public ResponseEntity<DispatchActionResponse> acceptOffer(
            @PathVariable String offerId,
            Authentication auth
    ) {
        String riderId = requireActorId(auth, null);
        DispatchOffer offer = offerRepository.findByIdAndRiderId(offerId, riderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offer not found"));

        if (!"PENDING".equals(offer.getStatus()) || offer.getExpiresAt().isBefore(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Offer is no longer active");
        }

        int reserved = riderRepository.tryIncrementActiveOrders(riderId);
        if (reserved == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Rider at full capacity");
        }

        int assigned = orderRepository.tryAssignRider(offer.getOrderId(), riderId, OrderStatus.ACCEPTED);
        if (assigned == 0) {
            assigned = orderRepository.tryAssignRider(offer.getOrderId(), riderId, OrderStatus.READY);
        }
        if (assigned == 0) {
            riderRepository.decrementActiveOrders(riderId);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Order already assigned or not dispatchable");
        }

        offer.setStatus("ACCEPTED");
        offerRepository.save(offer);
        offerRepository.expireOtherPendingOffers(offer.getOrderId(), offer.getId());

        recordEvent(offer.getOrderId(), "RIDER_ASSIGNED", "{\"rider_id\":\"" + riderId + "\",\"offer_id\":\"" + offerId + "\"}");
        return ResponseEntity.ok(new DispatchActionResponse(
                offer.getId(),
                offer.getOrderId(),
                riderId,
                null,
                null,
                "ACCEPTED",
                null
        ));
    }

    @PostMapping("/riders/offers/{offerId}/reject")
    @Transactional
    public ResponseEntity<DispatchActionResponse> rejectOffer(
            @PathVariable String offerId,
            Authentication auth
    ) {
        String riderId = requireActorId(auth, null);
        DispatchOffer offer = offerRepository.findByIdAndRiderId(offerId, riderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Offer not found"));

        if (!"PENDING".equals(offer.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Offer already resolved");
        }

        offer.setStatus("REJECTED");
        offerRepository.save(offer);

        return ResponseEntity.ok(new DispatchActionResponse(
                offer.getId(),
                offer.getOrderId(),
                riderId,
                null,
                null,
                "REJECTED",
                null
        ));
    }

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void sweepExpiredOffers() {
        List<DispatchOffer> expired = offerRepository.findByStatusAndExpiresAtBefore("PENDING", Instant.now());
        for (DispatchOffer offer : expired) {
            offer.setStatus("EXPIRED");
            offerRepository.save(offer);
        }
    }

    private List<String> findNearbyRiders(double lat, double lng, double radiusKm, int limit) {
        List<String> ids = new ArrayList<>();
        try {
            Circle area = new Circle(new Point(lng, lat), new Distance(radiusKm, Metrics.KILOMETERS));
            RedisGeoCommands.GeoRadiusCommandArgs args = RedisGeoCommands.GeoRadiusCommandArgs
                    .newGeoRadiusArgs()
                    .sortAscending()
                    .limit(limit);
            GeoResults<RedisGeoCommands.GeoLocation<String>> results = redisTemplate.opsForGeo().radius(GEO_KEY, area, args);
            if (results != null) {
                for (GeoResult<RedisGeoCommands.GeoLocation<String>> res : results) {
                    ids.add(res.getContent().getName());
                }
            }
        } catch (Exception ignored) {
            // Fallback to DB riders if Redis GEO is unavailable
        }

        if (ids.isEmpty()) {
            riderRepository.findAll().stream()
                    .limit(limit)
                    .forEach(r -> ids.add(r.getUserId()));
        }
        return ids;
    }

    private String requireActorId(Authentication auth, String fallbackId) {
        if (auth != null && auth.getName() != null && !auth.getName().isBlank()) {
            return auth.getName();
        }
        if (fallbackId != null && !fallbackId.isBlank()) {
            return fallbackId;
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing authenticated actor");
    }

    private void recordEvent(String orderId, String type, String payloadJson) {
        OrderEvent event = new OrderEvent();
        event.setOrderId(orderId);
        event.setEventType(type);
        event.setPayloadJson(payloadJson);
        orderEventRepository.save(event);
    }

    public record LocationRequest(
            String riderId,
            @NotNull Double lat,
            @NotNull Double lng
    ) {}

    public record FanoutResponse(
            String order_id,
            int offers_created,
            List<DispatchOffer> offers
    ) {}

    public record DispatchActionResponse(
            String offer_id,
            String order_id,
            String rider_id,
            Double lat,
            Double lng,
            String status,
            String updated_at
    ) {}
}