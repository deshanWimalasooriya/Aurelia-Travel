package com.aureliatravel.backend.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** A previewed change to a saved trip, waiting for its owner to apply it. */
@Entity
@Table(name = "trip_proposals")
public class TripProposal {

    public static final String PENDING = "PENDING";
    public static final String APPLIED = "APPLIED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trip_id", nullable = false, updatable = false)
    private Long tripId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, length = 20)
    private String status = PENDING;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private List<Map<String, Object>> edits;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "proposed_itinerary", columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> proposedItinerary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> summary;

    @Column(name = "trip_fingerprint", nullable = false, length = 64)
    private String tripFingerprint;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "applied_at")
    private Instant appliedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTripId() { return tripId; }
    public void setTripId(Long tripId) { this.tripId = tripId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public List<Map<String, Object>> getEdits() { return edits; }
    public void setEdits(List<Map<String, Object>> edits) { this.edits = edits; }
    public Map<String, Object> getProposedItinerary() { return proposedItinerary; }
    public void setProposedItinerary(Map<String, Object> proposedItinerary) { this.proposedItinerary = proposedItinerary; }
    public Map<String, Object> getSummary() { return summary; }
    public void setSummary(Map<String, Object> summary) { this.summary = summary; }
    public String getTripFingerprint() { return tripFingerprint; }
    public void setTripFingerprint(String tripFingerprint) { this.tripFingerprint = tripFingerprint; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getAppliedAt() { return appliedAt; }
    public void setAppliedAt(Instant appliedAt) { this.appliedAt = appliedAt; }
}
