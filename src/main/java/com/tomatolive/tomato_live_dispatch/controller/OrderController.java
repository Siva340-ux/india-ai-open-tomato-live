package com.tomatolive.tomato_live_dispatch.controller;

import com.tomatolive.tomato_live_dispatch.domain.OrderStatus;
import com.tomatolive.tomato_live_dispatch.domain.PaymentStatus;
import com.tomatolive.tomato_live_dispatch.entity.FoodOrder;
import com.tomatolive.tomato_live_dispatch.entity.OrderEvent;
import com.tomatolive.tomato_live_dispatch.repository.FoodOrderRepository;
import com.tomatolive.tomato_live_dispatch.repository.OrderEventRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final FoodOrderRepository orderRepository;
    private final OrderEventRepository orderEventRepository;

    public OrderController(
            FoodOrderRepository orderRepository,
            OrderEventRepository orderEventRepository
    ) {
        this.orderRepository = orderRepository;
        this.orderEventRepository = orderEventRepository;
    }

    @PostMapping
    @Transactional
    public ResponseEntity<OrderResponse> createOrder(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest req,
            Authentication auth
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key header is required");
        }

        String actorId = (auth != null && auth.getName() != null) ? auth.getName() : req.customerId();
        String hash = computeRequestHash(actorId, req);

        Optional<FoodOrder> existing = orderRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return resolveIdempotentOrder(existing.get(), hash);
        }

        FoodOrder order = new FoodOrder();
        order.setCustomerId(actorId);
        order.setRestaurantId(req.restaurantId());
        order.setTotal(req.total());
        order.setCustomerLat(req.customerLat());
        order.setCustomerLng(req.customerLng());
        order.setStatus(OrderStatus.PLACED);
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setIdempotencyKey(idempotencyKey);
        order.setRequestHash(hash);

        try {
            FoodOrder saved = orderRepository.saveAndFlush(order);
            recordEvent(saved.getId(), "ORDER_PLACED", "{\"idempotency_key\":\"" + idempotencyKey + "\"}");
            return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(saved));
        } catch (DataIntegrityViolationException ex) {
            FoodOrder raceWinner = orderRepository.findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> ex);
            return resolveIdempotentOrder(raceWinner, hash);
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderDetailResponse> getOrder(@PathVariable String id) {
        FoodOrder order = orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        List<OrderEvent> events = orderEventRepository.findByOrderIdOrderByCreatedAtAsc(id);
        return ResponseEntity.ok(new OrderDetailResponse(toResponse(order), events));
    }

    @PostMapping("/{id}/status")
    @Transactional
    public ResponseEntity<OrderResponse> updateStatus(
            @PathVariable String id,
            @Valid @RequestBody StatusUpdateRequest req
    ) {
        FoodOrder order = orderRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));

        OrderStatus target = req.status();
        OrderStatus current = order.getStatus();

        if (!isValidTransition(current, target)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid transition from " + current + " to " + target
            );
        }

        if (target == OrderStatus.ACCEPTED && order.getPaymentStatus() != PaymentStatus.PAID) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot be ACCEPTED before payment is PAID"
            );
        }

        order.setStatus(target);
        FoodOrder saved = orderRepository.save(order);
        recordEvent(saved.getId(), "STATUS_" + target.name(), "{\"from\":\"" + current + "\",\"to\":\"" + target + "\"}");

        return ResponseEntity.ok(toResponse(saved));
    }

    private ResponseEntity<OrderResponse> resolveIdempotentOrder(FoodOrder existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency-Key reused with different request payload"
            );
        }
        return ResponseEntity.ok(toResponse(existing));
    }

    private boolean isValidTransition(OrderStatus current, OrderStatus target) {
        if (current == target) return true;
        return switch (current) {
            case PLACED -> target == OrderStatus.ACCEPTED || target == OrderStatus.CANCELLED;
            case ACCEPTED -> target == OrderStatus.READY || target == OrderStatus.CANCELLED;
            case READY -> target == OrderStatus.PICKED_UP || target == OrderStatus.CANCELLED;
            case PICKED_UP -> target == OrderStatus.DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
    }

    private void recordEvent(String orderId, String type, String payloadJson) {
        OrderEvent event = new OrderEvent();
        event.setOrderId(orderId);
        event.setEventType(type);
        event.setPayloadJson(payloadJson);
        orderEventRepository.save(event);
    }

    private String computeRequestHash(String customerId, CreateOrderRequest req) {
        String canonical = String.join("|",
                customerId,
                req.restaurantId(),
                req.total().stripTrailingZeros().toPlainString(),
                String.valueOf(req.customerLat()),
                String.valueOf(req.customerLng())
        );
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private OrderResponse toResponse(FoodOrder o) {
        return new OrderResponse(
                o.getId(),
                o.getCustomerId(),
                o.getRestaurantId(),
                o.getRiderId(),
                o.getStatus(),
                o.getPaymentStatus(),
                o.getTotal(),
                o.getCustomerLat(),
                o.getCustomerLng(),
                o.getCreatedAt().toString(),
                o.getUpdatedAt().toString()
        );
    }

    public record CreateOrderRequest(
            String customerId,
            @NotBlank String restaurantId,
            @NotNull @DecimalMin("0.01") BigDecimal total,
            Double customerLat,
            Double customerLng
    ) {}

    public record StatusUpdateRequest(@NotNull OrderStatus status) {}

    public record OrderResponse(
            String id,
            String customer_id,
            String restaurant_id,
            String rider_id,
            OrderStatus status,
            PaymentStatus payment_status,
            BigDecimal total,
            Double customer_lat,
            Double customer_lng,
            String created_at,
            String updated_at
    ) {}

    public record OrderDetailResponse(OrderResponse order, List<OrderEvent> events) {}
}