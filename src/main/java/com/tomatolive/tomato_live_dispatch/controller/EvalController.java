package com.tomatolive.tomato_live_dispatch.controller;

import com.tomatolive.tomato_live_dispatch.config.AppProperties;
import com.tomatolive.tomato_live_dispatch.domain.Role;
import com.tomatolive.tomato_live_dispatch.entity.AppUser;
import com.tomatolive.tomato_live_dispatch.entity.RestaurantProfile;
import com.tomatolive.tomato_live_dispatch.entity.RiderProfile;
import com.tomatolive.tomato_live_dispatch.repository.AppUserRepository;
import com.tomatolive.tomato_live_dispatch.repository.RestaurantProfileRepository;
import com.tomatolive.tomato_live_dispatch.repository.RiderProfileRepository;
import com.tomatolive.tomato_live_dispatch.security.JwtService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/eval")
public class EvalController {

    private final AppProperties appProperties;
    private final AppUserRepository userRepository;
    private final RiderProfileRepository riderRepository;
    private final RestaurantProfileRepository restaurantRepository;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate redisTemplate;

    public EvalController(
            AppProperties appProperties,
            AppUserRepository userRepository,
            RiderProfileRepository riderRepository,
            RestaurantProfileRepository restaurantRepository,
            JwtService jwtService,
            PasswordEncoder passwordEncoder,
            StringRedisTemplate redisTemplate
    ) {
        this.appProperties = appProperties;
        this.userRepository = userRepository;
        this.riderRepository = riderRepository;
        this.restaurantRepository = restaurantRepository;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.redisTemplate = redisTemplate;
    }

    @PostMapping("/actors")
    public ResponseEntity<EvalActorsResponse> createActors(@Valid @RequestBody EvalActorsRequest req) {
        if (!appProperties.isEvalHooksEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Eval hooks disabled");
        }

        int capacity = (req.riderCapacity() != null && req.riderCapacity() > 0) ? req.riderCapacity() : 2;
        double baseLat = req.near().lat();
        double baseLng = req.near().lng();
        String runTag = UUID.randomUUID().toString().substring(0, 8);

        List<RiderActor> riders = new ArrayList<>();
        for (int i = 0; i < req.riders(); i++) {
            String id = UUID.randomUUID().toString();
            AppUser user = saveUser(id, Role.RIDER, "eval-rider-" + runTag + "-" + i);

            RiderProfile profile = new RiderProfile();
            profile.setUserId(id);
            profile.setCapacity(capacity);
            profile.setActiveOrders(0);
            profile.setLastSeenAt(Instant.now());
            riderRepository.save(profile);

            double lat = baseLat + (i * 0.001);
            double lng = baseLng + (i * 0.001);
            try {
                redisTemplate.opsForGeo().add("riders:locations", new org.springframework.data.geo.Point(lng, lat), id);
                redisTemplate.opsForValue().set("rider:alive:" + id, "1", Duration.ofSeconds(60));
            } catch (Exception ignored) {
                // Keep actor creation resilient if Redis is not started during unit/smoke boot
            }

            riders.add(new RiderActor(id, jwtService.generateToken(id, Role.RIDER), capacity));
        }

        List<ActorToken> restaurants = new ArrayList<>();
        for (int i = 0; i < req.restaurants(); i++) {
            String id = UUID.randomUUID().toString();
            saveUser(id, Role.RESTAURANT, "eval-rest-" + runTag + "-" + i);

            RestaurantProfile profile = new RestaurantProfile();
            profile.setUserId(id);
            profile.setName("Eval Kitchen " + (i + 1));
            profile.setLat(baseLat);
            profile.setLng(baseLng);
            restaurantRepository.save(profile);

            restaurants.add(new ActorToken(id, jwtService.generateToken(id, Role.RESTAURANT)));
        }

        List<ActorToken> customers = new ArrayList<>();
        for (int i = 0; i < req.customers(); i++) {
            String id = UUID.randomUUID().toString();
            saveUser(id, Role.CUSTOMER, "eval-cust-" + runTag + "-" + i);
            customers.add(new ActorToken(id, jwtService.generateToken(id, Role.CUSTOMER)));
        }

        return ResponseEntity.ok(new EvalActorsResponse(riders, restaurants, customers));
    }

    private AppUser saveUser(String id, Role role, String handle) {
        AppUser user = new AppUser();
        user.setId(id);
        user.setRole(role);
        user.setHandle(handle);
        user.setPasswordHash(passwordEncoder.encode("eval-secret"));
        return userRepository.save(user);
    }

    public record LatLng(@NotNull Double lat, @NotNull Double lng) {}

    public record EvalActorsRequest(
            @Min(0) int riders,
            @Min(0) int restaurants,
            @Min(0) int customers,
            @NotNull @Valid LatLng near,
            Integer riderCapacity
    ) {}

    public record RiderActor(String id, String token, int capacity) {}
    public record ActorToken(String id, String token) {}
    public record EvalActorsResponse(List<RiderActor> riders, List<ActorToken> restaurants, List<ActorToken> customers) {}
}