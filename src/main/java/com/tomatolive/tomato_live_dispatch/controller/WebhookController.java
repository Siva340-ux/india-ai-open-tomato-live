package com.tomatolive.tomato_live_dispatch.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.tomatolive.tomato_live_dispatch.config.AppProperties;
import com.tomatolive.tomato_live_dispatch.domain.PaymentStatus;
import com.tomatolive.tomato_live_dispatch.entity.OrderEvent;
import com.tomatolive.tomato_live_dispatch.entity.ProcessedWebhook;
import com.tomatolive.tomato_live_dispatch.repository.FoodOrderRepository;
import com.tomatolive.tomato_live_dispatch.repository.OrderEventRepository;
import com.tomatolive.tomato_live_dispatch.repository.ProcessedWebhookRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/payments")
public class WebhookController {

    private final AppProperties appProperties;
    private final ProcessedWebhookRepository processedWebhookRepository;
    private final FoodOrderRepository orderRepository;
    private final OrderEventRepository orderEventRepository;
    private final ObjectMapper objectMapper;

    public WebhookController(
            AppProperties appProperties,
            ProcessedWebhookRepository processedWebhookRepository,
            FoodOrderRepository orderRepository,
            OrderEventRepository orderEventRepository,
            ObjectMapper objectMapper
    ) {
        this.appProperties = appProperties;
        this.processedWebhookRepository = processedWebhookRepository;
        this.orderRepository = orderRepository;
        this.orderEventRepository = orderEventRepository;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/webhook")
    @Transactional
    public ResponseEntity<WebhookResponse> handleWebhook(
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody byte[] rawBody
    ) {
        String secret = appProperties.getWebhookSecret();
        if (!verifyHmacSha256(rawBody, secret, signature)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook signature");
        }

        JsonNode payload;
        try {
            payload = objectMapper.readTree(rawBody);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Malformed webhook JSON");
        }

        String eventId = payload.path("event_id").asText(null);
        String orderId = payload.path("order_id").asText(null);
        String status = payload.path("status").asText("PAID");

        if (eventId == null || eventId.isBlank() || orderId == null || orderId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing event_id or order_id");
        }

        if (processedWebhookRepository.existsById(eventId)) {
            return ResponseEntity.ok(new WebhookResponse("duplicate", eventId, orderId, null));
        }

        ProcessedWebhook record = new ProcessedWebhook();
        record.setEventId(eventId);
        record.setOrderId(orderId);
        try {
            processedWebhookRepository.saveAndFlush(record);
        } catch (DataIntegrityViolationException dup) {
            return ResponseEntity.ok(new WebhookResponse("duplicate", eventId, orderId, null));
        }

        PaymentStatus paymentStatus = "FAILED".equalsIgnoreCase(status)
                ? PaymentStatus.FAILED
                : PaymentStatus.PAID;

        orderRepository.updatePaymentStatus(orderId, paymentStatus);

        OrderEvent event = new OrderEvent();
        event.setOrderId(orderId);
        event.setEventType("PAYMENT_" + paymentStatus.name());
        event.setPayloadJson(new String(rawBody, StandardCharsets.UTF_8));
        orderEventRepository.save(event);

        return ResponseEntity.ok(new WebhookResponse("processed", eventId, orderId, paymentStatus.name()));
    }

    private boolean verifyHmacSha256(byte[] rawBody, String secret, String providedSig) {
        if (secret == null || secret.isBlank() || providedSig == null || providedSig.isBlank()) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] computed = mac.doFinal(rawBody);
            String computedHex = HexFormat.of().formatHex(computed);

            String normalized = providedSig.trim();
            if (normalized.startsWith("sha256=")) {
                normalized = normalized.substring(7);
            }
            byte[] expectedBytes = normalized.toLowerCase().getBytes(StandardCharsets.UTF_8);
            byte[] actualBytes = computedHex.toLowerCase().getBytes(StandardCharsets.UTF_8);
            return MessageDigest.isEqual(expectedBytes, actualBytes);
        } catch (Exception e) {
            return false;
        }
    }

    public record WebhookResponse(
            String status,
            String event_id,
            String order_id,
            String payment_status
    ) {}
}
