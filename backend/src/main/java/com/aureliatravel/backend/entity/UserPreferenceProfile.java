package com.aureliatravel.backend.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Entity
@Table(name = "user_preference_profiles")
public class UserPreferenceProfile {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "luxury_affinity_score", nullable = false)
    private Double luxuryAffinityScore = 0.5;

    @Column(name = "avg_preferred_hotel_price")
    private Double avgPreferredHotelPrice;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "vibe_weights", nullable = false, columnDefinition = "jsonb")
    private Map<String, Double> vibeWeights = defaultVibeWeights();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "preferred_amenities", nullable = false, columnDefinition = "jsonb")
    private Map<String, Double> preferredAmenities = new LinkedHashMap<>();

    @Column(name = "total_edits_tracked", nullable = false)
    private Integer totalEditsTracked = 0;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public static Map<String, Double> defaultVibeWeights() {
        Map<String, Double> defaults = new LinkedHashMap<>();
        defaults.put("chill", 0.5);
        defaults.put("calm", 0.5);
        defaults.put("adventure", 0.5);
        defaults.put("culture", 0.5);
        defaults.put("nature", 0.5);
        defaults.put("beach", 0.5);
        defaults.put("romantic", 0.5);
        defaults.put("luxury", 0.5);
        return defaults;
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Double getLuxuryAffinityScore() { return luxuryAffinityScore; }
    public void setLuxuryAffinityScore(Double luxuryAffinityScore) { this.luxuryAffinityScore = luxuryAffinityScore; }
    public Double getAvgPreferredHotelPrice() { return avgPreferredHotelPrice; }
    public void setAvgPreferredHotelPrice(Double avgPreferredHotelPrice) { this.avgPreferredHotelPrice = avgPreferredHotelPrice; }
    public Map<String, Double> getVibeWeights() { return vibeWeights; }
    public void setVibeWeights(Map<String, Double> vibeWeights) { this.vibeWeights = vibeWeights; }
    public Map<String, Double> getPreferredAmenities() { return preferredAmenities; }
    public void setPreferredAmenities(Map<String, Double> preferredAmenities) { this.preferredAmenities = preferredAmenities; }
    public Integer getTotalEditsTracked() { return totalEditsTracked; }
    public void setTotalEditsTracked(Integer totalEditsTracked) { this.totalEditsTracked = totalEditsTracked; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
