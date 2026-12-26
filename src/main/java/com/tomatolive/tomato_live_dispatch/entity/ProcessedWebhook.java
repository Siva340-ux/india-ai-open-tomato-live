package com.tomatolive.tomato_live_dispatch.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "processed_webhooks")
public class ProcessedWebhook {

    @Id
    @Column(name = "event_id", length = 128, nullable = false)
    private String eventId;

    @Column(name = "order_id", length = 36, nullable = false)
    private String orderId;

    @Column(name = "processed_at", nullable = false, updatable = false)
    private Instant processedAt;

    @PrePersist
    void prePersist() {
        if (processedAt == null) processedAt = Instant.now();
    }

    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public Instant getProcessedAt() { return processedAt; }
}