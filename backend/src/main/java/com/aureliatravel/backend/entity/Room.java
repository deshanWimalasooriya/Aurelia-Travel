package com.aureliatravel.backend.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "rooms")
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "hotel_id", nullable = false)
    private Long hotelId;

    @Column(nullable = false)
    private String name;

    @Column(name = "room_type", nullable = false, length = 100)
    private String roomType = "Deluxe";

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "price_per_night", nullable = false, precision = 10, scale = 2)
    private BigDecimal pricePerNight;

    @Column(name = "max_guests", nullable = false)
    private Integer maxGuests = 2;

    @Column(name = "total_quantity", nullable = false)
    private Integer totalQuantity = 5;

    @Column(name = "bed_type", length = 80)
    private String bedType = "Queen";

    @Column(name = "size_sqm")
    private Integer sizeSqm = 28;

    @Column(name = "bathroom_type", length = 80)
    private String bathroomType = "Private En-suite";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "custom_features", columnDefinition = "jsonb")
    private List<String> customFeatures = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "room_amenities", columnDefinition = "jsonb")
    private List<String> roomAmenities = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "bathroom_amenities", columnDefinition = "jsonb")
    private List<String> bathroomAmenities = new ArrayList<>();

    @Column(name = "max_children", nullable = false)
    private Integer maxChildren = 0;

    @Column(name = "view_type", length = 80)
    private String viewType;

    @Column(name = "has_breakfast", nullable = false)
    private Boolean hasBreakfast = false;

    @Column(name = "is_refundable", nullable = false)
    private Boolean isRefundable = true;

    @Column(name = "smoking_allowed", nullable = false)
    private Boolean smokingAllowed = false;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    /** Set when a manager deletes the room; the row stays because bookings refer to it. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getHotelId() { return hotelId; }
    public void setHotelId(Long hotelId) { this.hotelId = hotelId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRoomType() { return roomType; }
    public void setRoomType(String roomType) { this.roomType = roomType; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getPricePerNight() { return pricePerNight; }
    public void setPricePerNight(BigDecimal pricePerNight) { this.pricePerNight = pricePerNight; }
    public Integer getMaxGuests() { return maxGuests; }
    public void setMaxGuests(Integer maxGuests) { this.maxGuests = maxGuests; }
    public Integer getTotalQuantity() { return totalQuantity; }
    public void setTotalQuantity(Integer totalQuantity) { this.totalQuantity = totalQuantity; }
    public String getBedType() { return bedType; }
    public void setBedType(String bedType) { this.bedType = bedType; }
    public Integer getSizeSqm() { return sizeSqm; }
    public void setSizeSqm(Integer sizeSqm) { this.sizeSqm = sizeSqm; }
    public String getBathroomType() { return bathroomType; }
    public void setBathroomType(String bathroomType) { this.bathroomType = bathroomType; }
    public List<String> getCustomFeatures() { return customFeatures; }
    public void setCustomFeatures(List<String> customFeatures) { this.customFeatures = customFeatures; }
    public List<String> getRoomAmenities() { return roomAmenities; }
    public void setRoomAmenities(List<String> roomAmenities) { this.roomAmenities = roomAmenities; }
    public List<String> getBathroomAmenities() { return bathroomAmenities; }
    public void setBathroomAmenities(List<String> bathroomAmenities) { this.bathroomAmenities = bathroomAmenities; }
    public Boolean getIsActive() { return isActive; }
    public void setIsActive(Boolean active) { isActive = active; }
    public Integer getMaxChildren() { return maxChildren; }
    public void setMaxChildren(Integer maxChildren) { this.maxChildren = maxChildren; }
    public String getViewType() { return viewType; }
    public void setViewType(String viewType) { this.viewType = viewType; }
    public Boolean getHasBreakfast() { return hasBreakfast; }
    public void setHasBreakfast(Boolean hasBreakfast) { this.hasBreakfast = hasBreakfast; }
    public Boolean getIsRefundable() { return isRefundable; }
    public void setIsRefundable(Boolean refundable) { isRefundable = refundable; }
    public Boolean getSmokingAllowed() { return smokingAllowed; }
    public void setSmokingAllowed(Boolean smokingAllowed) { this.smokingAllowed = smokingAllowed; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
