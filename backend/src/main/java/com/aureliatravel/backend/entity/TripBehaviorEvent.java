package com.aureliatravel.backend.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

@Entity
@Table(name = "trip_behavior_events")
public class TripBehaviorEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "trip_id")
    private Long tripId;

    @Column(name = "event_type", nullable = false, length = 30)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "previous_item_json", columnDefinition = "jsonb")
    private Map<String, Object> previousItemJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "new_item_json", columnDefinition = "jsonb")
    private Map<String, Object> newItemJson;

    @Column(name = "price_delta")
    private Double priceDelta = 0.0;

    @Column(name = "tier_delta")
    private Integer tierDelta = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "inferred_signals", columnDefinition = "jsonb")
    private Map<String, Object> inferredSignals;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Long getTripId() { return tripId; }
    public void setTripId(Long tripId) { this.tripId = tripId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public Map<String, Object> getPreviousItemJson() { return previousItemJson; }
    public void setPreviousItemJson(Map<String, Object> previousItemJson) { this.previousItemJson = previousItemJson; }
    public Map<String, Object> getNewItemJson() { return newItemJson; }
    public void setNewItemJson(Map<String, Object> newItemJson) { this.newItemJson = newItemJson; }
    public Double getPriceDelta() { return priceDelta; }
    public void setPriceDelta(Double priceDelta) { this.priceDelta = priceDelta; }
    public Integer getTierDelta() { return tierDelta; }
    public void setTierDelta(Integer tierDelta) { this.tierDelta = tierDelta; }
    public Map<String, Object> getInferredSignals() { return inferredSignals; }
    public void setInferredSignals(Map<String, Object> inferredSignals) { this.inferredSignals = inferredSignals; }
    public Instant getCreatedAt() { return createdAt; }
}
