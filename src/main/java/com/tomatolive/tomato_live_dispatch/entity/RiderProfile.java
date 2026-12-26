package com.tomatolive.tomato_live_dispatch.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "riders")
public class RiderProfile {

    @Id
    @Column(name = "user_id", length = 36, nullable = false)
    private String userId;

    @Column(nullable = false)
    private int capacity = 2;

    @Column(name = "active_orders", nullable = false)
    private int activeOrders = 0;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public int getCapacity() { return capacity; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
    public int getActiveOrders() { return activeOrders; }
    public void setActiveOrders(int activeOrders) { this.activeOrders = activeOrders; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }
}