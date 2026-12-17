package com.aureliatravel.backend.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "tourist_places")
public class TouristPlace {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 100)
    private String province;

    @Column(nullable = false, length = 100)
    private String district;

    @Column(nullable = false, length = 120)
    private String city;

    @Column(nullable = false, length = 80)
    private String category;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal longitude;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "vibe_tags", columnDefinition = "jsonb")
    private List<String> vibeTags = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "ideal_partners", columnDefinition = "jsonb")
    private List<String> idealPartners = new ArrayList<>(List.of("Solo", "Couple", "Friends", "Family"));

    @Column(name = "budget_tier", nullable = false, length = 20)
    private String budgetTier = "mid";

    @Column(name = "entry_fee_usd", nullable = false, precision = 8, scale = 2)
    private BigDecimal entryFeeUsd = BigDecimal.ZERO;

    @Column(name = "estimated_duration_mins", nullable = false)
    private Integer estimatedDurationMins = 90;

    @Column(name = "requires_own_vehicle", nullable = false)
    private Boolean requiresOwnVehicle = false;

    @Column(name = "road_accessibility", nullable = false, length = 20)
    private String roadAccessibility = "easy";

    @Column(name = "best_time_of_day", nullable = false, length = 20)
    private String bestTimeOfDay = "any";

    @Column(name = "crowd_level", nullable = false, length = 20)
    private String crowdLevel = "medium";

    @Column(name = "is_indoor", nullable = false)
    private Boolean isIndoor = false;

    @Column(name = "weather_sensitivity", nullable = false, length = 20)
    private String weatherSensitivity = "medium";

    @Column(nullable = false, precision = 3, scale = 2)
    private BigDecimal rating = new BigDecimal("4.50");

    @Column(name = "popularity_score", nullable = false, precision = 4, scale = 2)
    private BigDecimal popularityScore = new BigDecimal("7.50");

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "image_url", columnDefinition = "TEXT")
    private String imageUrl;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void preUpdate() { this.updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getProvince() { return province; }
    public void setProvince(String province) { this.province = province; }
    public String getDistrict() { return district; }
    public void setDistrict(String district) { this.district = district; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }
    public List<String> getVibeTags() { return vibeTags; }
    public void setVibeTags(List<String> vibeTags) { this.vibeTags = vibeTags; }
    public List<String> getIdealPartners() { return idealPartners; }
    public void setIdealPartners(List<String> idealPartners) { this.idealPartners = idealPartners; }
    public String getBudgetTier() { return budgetTier; }
    public void setBudgetTier(String budgetTier) { this.budgetTier = budgetTier; }
    public BigDecimal getEntryFeeUsd() { return entryFeeUsd; }
    public void setEntryFeeUsd(BigDecimal entryFeeUsd) { this.entryFeeUsd = entryFeeUsd; }
    public Integer getEstimatedDurationMins() { return estimatedDurationMins; }
    public void setEstimatedDurationMins(Integer estimatedDurationMins) { this.estimatedDurationMins = estimatedDurationMins; }
    public Boolean getRequiresOwnVehicle() { return requiresOwnVehicle; }
    public void setRequiresOwnVehicle(Boolean requiresOwnVehicle) { this.requiresOwnVehicle = requiresOwnVehicle; }
    public String getRoadAccessibility() { return roadAccessibility; }
    public void setRoadAccessibility(String roadAccessibility) { this.roadAccessibility = roadAccessibility; }
    public String getBestTimeOfDay() { return bestTimeOfDay; }
    public void setBestTimeOfDay(String bestTimeOfDay) { this.bestTimeOfDay = bestTimeOfDay; }
    public String getCrowdLevel() { return crowdLevel; }
    public void setCrowdLevel(String crowdLevel) { this.crowdLevel = crowdLevel; }
    public Boolean getIsIndoor() { return isIndoor; }
    public void setIsIndoor(Boolean indoor) { isIndoor = indoor; }
    public String getWeatherSensitivity() { return weatherSensitivity; }
    public void setWeatherSensitivity(String weatherSensitivity) { this.weatherSensitivity = weatherSensitivity; }
    public BigDecimal getRating() { return rating; }
    public void setRating(BigDecimal rating) { this.rating = rating; }
    public BigDecimal getPopularityScore() { return popularityScore; }
    public void setPopularityScore(BigDecimal popularityScore) { this.popularityScore = popularityScore; }
    public Boolean getIsActive() { return isActive; }
    public void setIsActive(Boolean active) { isActive = active; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public Instant getCreatedAt() { return createdAt; }
}
