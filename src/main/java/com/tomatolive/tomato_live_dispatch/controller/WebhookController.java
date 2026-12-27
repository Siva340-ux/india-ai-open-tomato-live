package com.tomatolive.tomato_live_dispatch.controller;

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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

@RestController
@RequestMapping("/api/payments")
public class WebhookController {

    private static final long MAX_TIMESTAMP_DRIFT_SECONDS = 300;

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
        if (rawBody == null || rawBody.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empty webhook body");
        }
        if (!verifySignature(rawBody, secret, signature)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook signature");
        }

        JsonNode payload;
        try {
            payload = objectMapper.readTree(rawBody);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Malformed webhook JSON");
        }

        JsonNode dataNode = payload.path("data");
        String eventId = firstNonBlank(
                payload.path("id").asString(null),
                payload.path("event_id").asString(null),
                payload.path("eventId").asString(null)
        );
        String orderId = firstNonBlank(
                dataNode.path("order_id").asString(null),
                dataNode.path("orderId").asString(null),
                payload.path("order_id").asString(null),
                payload.path("orderId").asString(null)
        );
        String type = payload.path("type").asString("");
        String status = payload.path("status").asString("");

        if (eventId == null || orderId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing event id or order_id");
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

        PaymentStatus paymentStatus = resolvePaymentStatus(type, status);

        orderRepository.updatePaymentStatus(orderId, paymentStatus);

        OrderEvent event = new OrderEvent();
        event.setOrderId(orderId);
        event.setEventType("PAYMENT_" + paymentStatus.name());
        event.setPayloadJson(new String(rawBody, StandardCharsets.UTF_8));
        orderEventRepository.save(event);

        return ResponseEntity.ok(new WebhookResponse("processed", eventId, orderId, paymentStatus.name()));
    }

    private boolean verifySignature(byte[] rawBody, String secret, String providedSig) {
        if (secret == null || secret.isBlank() || providedSig == null || providedSig.isBlank()) {
            return false;
        }

        String trimmed = providedSig.trim();
        if (trimmed.contains("t=") && trimmed.contains("v1=")) {
            return verifyTimestampedSignature(rawBody, secret, trimmed);
        }
        return verifyLegacyHexSignature(rawBody, secret, trimmed);
    }

    private boolean verifyTimestampedSignature(byte[] rawBody, String secret, String header) {
        String timestamp = null;
        String v1 = null;

        for (String part : header.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            if ("t".equals(kv[0])) timestamp = kv[1].trim();
            if ("v1".equals(kv[0])) v1 = kv[1].trim();
        }

        if (timestamp == null || v1 == null) {
            return false;
        }

        long ts;
        try {
            ts = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            return false;
        }

        long now = Instant.now().getEpochSecond();
        if (Math.abs(now - ts) > MAX_TIMESTAMP_DRIFT_SECONDS) {
            return false;
        }

        String rawText = new String(rawBody, StandardCharsets.UTF_8);
        String signedPayload = timestamp + "." + rawText;
        String expectedHex = hmacSha256Hex(secret, signedPayload.getBytes(StandardCharsets.UTF_8));
        return constantTimeEquals(v1.toLowerCase(), expectedHex);
    }

    private boolean verifyLegacyHexSignature(byte[] rawBody, String secret, String providedSig) {
        String normalized = providedSig.startsWith("sha256=") ? providedSig.substring(7) : providedSig;
        String expectedHex = hmacSha256Hex(secret, rawBody);
        return constantTimeEquals(normalized.toLowerCase(), expectedHex);
    }

    private String hmacSha256Hex(String secret, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data));
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Signature computation failed");
        }
    }

    private boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8)
        );
    }

    private PaymentStatus resolvePaymentStatus(String type, String status) {
        if ("payment.failed".equalsIgnoreCase(type) || "FAILED".equalsIgnoreCase(status)) {
            return PaymentStatus.FAILED;
        }
        return PaymentStatus.PAID;
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return null;
    }

    public record WebhookResponse(
            String status,
            String event_id,
            String order_id,
            String payment_status
    ) {}
}