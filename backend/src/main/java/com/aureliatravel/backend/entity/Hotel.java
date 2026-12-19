package com.aureliatravel.backend.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "hotels")
public class Hotel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "manager_id")
    private Long managerId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, length = 120)
    private String city;

    @Column(length = 120)
    private String district;

    @Column(length = 120)
    private String province;

    @Column(length = 500)
    private String address;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "property_type", nullable = false, length = 60)
    private String propertyType = "Hotel";

    @Column(name = "star_rating")
    private Integer starRating = 4;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal latitude = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 7)
    private BigDecimal longitude = BigDecimal.ZERO;

    @Column(precision = 3, scale = 2)
    private BigDecimal rating = new BigDecimal("4.50");

    @Column(name = "review_count", nullable = false)
    private Integer reviewCount = 0;

    @Column(name = "commission_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal commissionRate = new BigDecimal("10.00");

    @Column(name = "pets_allowed", nullable = false)
    private Boolean petsAllowed = false;

    @Column(name = "smoking_allowed", nullable = false)
    private Boolean smokingAllowed = false;

    @Column(name = "parties_allowed", nullable = false)
    private Boolean partiesAllowed = false;

    @Column(name = "min_age")
    private Integer minAge = 18;

    @Column(name = "damage_deposit", precision = 10, scale = 2)
    private BigDecimal damageDeposit = BigDecimal.ZERO;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "custom_rules", columnDefinition = "jsonb")
    private List<String> customRules = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<String> services = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private List<String> languages = new ArrayList<>(List.of("English"));

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "accepted_payments", columnDefinition = "jsonb")
    private List<String> acceptedPayments = new ArrayList<>(List.of("Card", "Cash"));

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    @Column(length = 255)
    private String email;

    @Column(length = 40)
    private String phone;

    @Column(length = 300)
    private String website;

    @Column(name = "check_in_time", nullable = false, length = 5)
    private String checkInTime = "14:00";

    @Column(name = "check_out_time", nullable = false, length = 5)
    private String checkOutTime = "11:00";

    @Column(name = "cancellation_policy_hours", nullable = false)
    private Integer cancellationPolicyHours = 24;

    /** Amenities the manager typed in; the shared ones are in hotel_amenities. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "custom_amenities", nullable = false, columnDefinition = "jsonb")
    private List<String> customAmenities = new ArrayList<>();

    @Column(nullable = false, length = 40)
    private String status = "approved";

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getManagerId() { return managerId; }
    public void setManagerId(Long managerId) { this.managerId = managerId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getDistrict() { return district; }
    public void setDistrict(String district) { this.district = district; }
    public String getProvince() { return province; }
    public void setProvince(String province) { this.province = province; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getPropertyType() { return propertyType; }
    public void setPropertyType(String propertyType) { this.propertyType = propertyType; }
    public Integer getStarRating() { return starRating; }
    public void setStarRating(Integer starRating) { this.starRating = starRating; }
    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }
    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }
    public BigDecimal getRating() { return rating; }
    public void setRating(BigDecimal rating) { this.rating = rating; }
    public Integer getReviewCount() { return reviewCount; }
    public void setReviewCount(Integer reviewCount) { this.reviewCount = reviewCount; }
    public BigDecimal getCommissionRate() { return commissionRate; }
    public void setCommissionRate(BigDecimal commissionRate) { this.commissionRate = commissionRate; }
    public Boolean getPetsAllowed() { return petsAllowed; }
    public void setPetsAllowed(Boolean petsAllowed) { this.petsAllowed = petsAllowed; }
    public Boolean getSmokingAllowed() { return smokingAllowed; }
    public void setSmokingAllowed(Boolean smokingAllowed) { this.smokingAllowed = smokingAllowed; }
    public Boolean getPartiesAllowed() { return partiesAllowed; }
    public void setPartiesAllowed(Boolean partiesAllowed) { this.partiesAllowed = partiesAllowed; }
    public Integer getMinAge() { return minAge; }
    public void setMinAge(Integer minAge) { this.minAge = minAge; }
    public BigDecimal getDamageDeposit() { return damageDeposit; }
    public void setDamageDeposit(BigDecimal damageDeposit) { this.damageDeposit = damageDeposit; }
    public List<String> getCustomRules() { return customRules; }
    public void setCustomRules(List<String> customRules) { this.customRules = customRules; }
    public List<String> getServices() { return services; }
    public void setServices(List<String> services) { this.services = services; }
    public List<String> getLanguages() { return languages; }
    public void setLanguages(List<String> languages) { this.languages = languages; }
    public List<String> getAcceptedPayments() { return acceptedPayments; }
    public void setAcceptedPayments(List<String> acceptedPayments) { this.acceptedPayments = acceptedPayments; }
    public String getPostalCode() { return postalCode; }
    public void setPostalCode(String postalCode) { this.postalCode = postalCode; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getWebsite() { return website; }
    public void setWebsite(String website) { this.website = website; }
    public String getCheckInTime() { return checkInTime; }
    public void setCheckInTime(String checkInTime) { this.checkInTime = checkInTime; }
    public String getCheckOutTime() { return checkOutTime; }
    public void setCheckOutTime(String checkOutTime) { this.checkOutTime = checkOutTime; }
    public Integer getCancellationPolicyHours() { return cancellationPolicyHours; }
    public void setCancellationPolicyHours(Integer cancellationPolicyHours) { this.cancellationPolicyHours = cancellationPolicyHours; }
    public List<String> getCustomAmenities() { return customAmenities; }
    public void setCustomAmenities(List<String> customAmenities) { this.customAmenities = customAmenities; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Boolean getIsActive() { return isActive; }
    public void setIsActive(Boolean active) { isActive = active; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
