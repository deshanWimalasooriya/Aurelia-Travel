package com.aureliatravel.backend.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "saved_trips")
public class SavedTrip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, length = 20)
    private String status = "SAVED";

    @Column(name = "destination_city", nullable = false, length = 120)
    private String destinationCity;

    @Column(name = "start_location", nullable = false, length = 120)
    private String startLocation = "Colombo";

    @Column(name = "end_location", nullable = false, length = 120)
    private String endLocation = "Colombo";

    @Column(name = "duration_days", nullable = false)
    private Integer durationDays = 2;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal budget = new BigDecimal("300.00");

    @Column(name = "target_budget_usd", nullable = false, precision = 10, scale = 2)
    private BigDecimal targetBudgetUsd = new BigDecimal("300.00");

    @Column(name = "total_estimated_cost_usd", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalEstimatedCostUsd = BigDecimal.ZERO;

    @Column(nullable = false, length = 40)
    private String partners = "Couple";

    @Column(name = "has_vehicle", nullable = false)
    private Boolean hasVehicle = false;

    @Column(name = "transport_mode", nullable = false, length = 60)
    private String transportMode = "Public / Tuk-Tuk";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<String> vibes = new ArrayList<>();

    @Column(length = 120)
    private String vibe;

    @Column(name = "surprise_reason", columnDefinition = "TEXT")
    private String surpriseReason;

    @Column(name = "accommodation_description", columnDefinition = "TEXT")
    private String accommodationDescription;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "itinerary_json", columnDefinition = "jsonb")
    private Map<String, Object> itineraryJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "weather_summary", columnDefinition = "jsonb")
    private Map<String, Object> weatherSummary;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "current_stop_index", nullable = false)
    private Integer currentStopIndex = 0;

    @Column(name = "last_known_lat")
    private Double lastKnownLat;

    @Column(name = "last_known_lng")
    private Double lastKnownLng;

    @Column(name = "last_location_updated_at")
    private Instant lastLocationUpdatedAt;

    @Column(name = "reused_from_trip_id")
    private Long reusedFromTripId;

    @Column(name = "share_uuid", nullable = false, unique = true)
    private UUID shareUuid = UUID.randomUUID();

    @Column(name = "is_public", nullable = false)
    private Boolean isPublic = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void preUpdate() { this.updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getDestinationCity() { return destinationCity; }
    public void setDestinationCity(String destinationCity) { this.destinationCity = destinationCity; }
    public String getStartLocation() { return startLocation; }
    public void setStartLocation(String startLocation) { this.startLocation = startLocation; }
    public String getEndLocation() { return endLocation; }
    public void setEndLocation(String endLocation) { this.endLocation = endLocation; }
    public Integer getDurationDays() { return durationDays; }
    public void setDurationDays(Integer durationDays) { this.durationDays = durationDays; }
    public BigDecimal getBudget() { return budget; }
    public void setBudget(BigDecimal budget) { this.budget = budget; }
    public BigDecimal getTargetBudgetUsd() { return targetBudgetUsd; }
    public void setTargetBudgetUsd(BigDecimal targetBudgetUsd) { this.targetBudgetUsd = targetBudgetUsd; }
    public BigDecimal getTotalEstimatedCostUsd() { return totalEstimatedCostUsd; }
    public void setTotalEstimatedCostUsd(BigDecimal totalEstimatedCostUsd) { this.totalEstimatedCostUsd = totalEstimatedCostUsd; }
    public String getPartners() { return partners; }
    public void setPartners(String partners) { this.partners = partners; }
    public Boolean getHasVehicle() { return hasVehicle; }
    public void setHasVehicle(Boolean hasVehicle) { this.hasVehicle = hasVehicle; }
    public String getTransportMode() { return transportMode; }
    public void setTransportMode(String transportMode) { this.transportMode = transportMode; }
    public List<String> getVibes() { return vibes; }
    public void setVibes(List<String> vibes) { this.vibes = vibes; }
    public String getVibe() { return vibe; }
    public void setVibe(String vibe) { this.vibe = vibe; }
    public String getSurpriseReason() { return surpriseReason; }
    public void setSurpriseReason(String surpriseReason) { this.surpriseReason = surpriseReason; }
    public String getAccommodationDescription() { return accommodationDescription; }
    public void setAccommodationDescription(String accommodationDescription) { this.accommodationDescription = accommodationDescription; }
    public Map<String, Object> getItineraryJson() { return itineraryJson; }
    public void setItineraryJson(Map<String, Object> itineraryJson) { this.itineraryJson = itineraryJson; }
    public Map<String, Object> getWeatherSummary() { return weatherSummary; }
    public void setWeatherSummary(Map<String, Object> weatherSummary) { this.weatherSummary = weatherSummary; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public Integer getCurrentStopIndex() { return currentStopIndex; }
    public void setCurrentStopIndex(Integer currentStopIndex) { this.currentStopIndex = currentStopIndex; }
    public Double getLastKnownLat() { return lastKnownLat; }
    public void setLastKnownLat(Double lastKnownLat) { this.lastKnownLat = lastKnownLat; }
    public Double getLastKnownLng() { return lastKnownLng; }
    public void setLastKnownLng(Double lastKnownLng) { this.lastKnownLng = lastKnownLng; }
    public Instant getLastLocationUpdatedAt() { return lastLocationUpdatedAt; }
    public void setLastLocationUpdatedAt(Instant lastLocationUpdatedAt) { this.lastLocationUpdatedAt = lastLocationUpdatedAt; }
    public Long getReusedFromTripId() { return reusedFromTripId; }
    public void setReusedFromTripId(Long reusedFromTripId) { this.reusedFromTripId = reusedFromTripId; }
    public UUID getShareUuid() { return shareUuid; }
    public void setShareUuid(UUID shareUuid) { this.shareUuid = shareUuid; }
    public Boolean getIsPublic() { return isPublic; }
    public void setIsPublic(Boolean aPublic) { isPublic = aPublic; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
