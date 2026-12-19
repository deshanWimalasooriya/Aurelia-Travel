package com.aureliatravel.backend.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(length = 50)
    private String phone;

    @Column(length = 100)
    private String country;

    @Column(name = "avatar_url", columnDefinition = "TEXT")
    private String avatarUrl;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "address_line_1")
    private String addressLine1;

    @Column(length = 100)
    private String city;

    @Column(nullable = false, length = 8)
    private String currency = "USD";

    @Column(nullable = false, length = 8)
    private String language = "EN";

    @Column(name = "email_promos", nullable = false)
    private Boolean emailPromos = true;

    @Column(name = "email_bookings", nullable = false)
    private Boolean emailBookings = true;

    @Column(nullable = false, length = 32)
    private String role = "USER";

    @Column(name = "google_id")
    private String googleId;

    @Column(name = "is_verified", nullable = false)
    private Boolean isVerified = false;

    @Column(name = "verification_token")
    private String verificationToken;

    @Column(name = "is_phone_verified", nullable = false)
    private Boolean isPhoneVerified = false;

    @Column(name = "phone_otp", length = 32)
    private String phoneOtp;

    @Column(name = "phone_otp_expiry")
    private Instant phoneOtpExpiry;

    @Column(name = "is_two_factor_enabled", nullable = false)
    private Boolean isTwoFactorEnabled = false;

    @Column(name = "two_factor_secret")
    private String twoFactorSecret;

    @Column(name = "reset_otp", length = 32)
    private String resetOtp;

    @Column(name = "reset_otp_expiry")
    private Instant resetOtpExpiry;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    /** Bumped to revoke every JWT issued before (logout, password reset, role change, suspension). */
    @Column(name = "token_version", nullable = false)
    private Integer tokenVersion = 0;

    @Column(name = "deleted_at")
    private Instant deletedAt;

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
    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }
    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getCountry() { return country; }
    public void setCountry(String country) { this.country = country; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(LocalDate dateOfBirth) { this.dateOfBirth = dateOfBirth; }
    public String getAddressLine1() { return addressLine1; }
    public void setAddressLine1(String addressLine1) { this.addressLine1 = addressLine1; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public Boolean getEmailPromos() { return emailPromos; }
    public void setEmailPromos(Boolean emailPromos) { this.emailPromos = emailPromos; }
    public Boolean getEmailBookings() { return emailBookings; }
    public void setEmailBookings(Boolean emailBookings) { this.emailBookings = emailBookings; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getGoogleId() { return googleId; }
    public void setGoogleId(String googleId) { this.googleId = googleId; }
    public Boolean getIsVerified() { return isVerified; }
    public void setIsVerified(Boolean verified) { isVerified = verified; }
    public String getVerificationToken() { return verificationToken; }
    public void setVerificationToken(String verificationToken) { this.verificationToken = verificationToken; }
    public Boolean getIsPhoneVerified() { return isPhoneVerified; }
    public void setIsPhoneVerified(Boolean phoneVerified) { isPhoneVerified = phoneVerified; }
    public String getPhoneOtp() { return phoneOtp; }
    public void setPhoneOtp(String phoneOtp) { this.phoneOtp = phoneOtp; }
    public Instant getPhoneOtpExpiry() { return phoneOtpExpiry; }
    public void setPhoneOtpExpiry(Instant phoneOtpExpiry) { this.phoneOtpExpiry = phoneOtpExpiry; }
    public Boolean getIsTwoFactorEnabled() { return isTwoFactorEnabled; }
    public void setIsTwoFactorEnabled(Boolean twoFactorEnabled) { isTwoFactorEnabled = twoFactorEnabled; }
    public String getTwoFactorSecret() { return twoFactorSecret; }
    public void setTwoFactorSecret(String twoFactorSecret) { this.twoFactorSecret = twoFactorSecret; }
    public String getResetOtp() { return resetOtp; }
    public void setResetOtp(String resetOtp) { this.resetOtp = resetOtp; }
    public Instant getResetOtpExpiry() { return resetOtpExpiry; }
    public void setResetOtpExpiry(Instant resetOtpExpiry) { this.resetOtpExpiry = resetOtpExpiry; }
    public Boolean getIsActive() { return isActive; }
    public void setIsActive(Boolean active) { isActive = active; }
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Integer getTokenVersion() { return tokenVersion != null ? tokenVersion : 0; }
    public void setTokenVersion(Integer tokenVersion) { this.tokenVersion = tokenVersion; }

    /** Revokes every token issued so far. */
    public void bumpTokenVersion() { this.tokenVersion = getTokenVersion() + 1; }
}
