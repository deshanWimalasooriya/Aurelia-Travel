package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.*;
import com.aureliatravel.backend.repository.*;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/**
 * Consolidates Reviews, Wishlists, Notifications, Finance/Commissions, Platform Settings, CRM Support, Live Chat, and Admin Governance.
 */
@Service
public class GovernanceService {

    private final ReviewRepository reviewRepository;
    private final WishlistRepository wishlistRepository;
    private final NotificationRepository notificationRepository;
    private final CommissionPaymentRepository commissionRepository;
    private final PlatformSettingRepository platformSettingRepository;
    private final ComplaintSuggestionRepository complaintRepository;
    private final ContactMessageRepository contactRepository;
    private final ChatMessageRepository chatRepository;
    private final ActivityLogRepository activityLogRepository;
    private final UserRepository userRepository;
    private final HotelRepository hotelRepository;
    private final BookingRepository bookingRepository;

    public GovernanceService(
            ReviewRepository reviewRepository,
            WishlistRepository wishlistRepository,
            NotificationRepository notificationRepository,
            CommissionPaymentRepository commissionRepository,
            PlatformSettingRepository platformSettingRepository,
            ComplaintSuggestionRepository complaintRepository,
            ContactMessageRepository contactRepository,
            ChatMessageRepository chatRepository,
            ActivityLogRepository activityLogRepository,
            UserRepository userRepository,
            HotelRepository hotelRepository,
            BookingRepository bookingRepository
    ) {
        this.reviewRepository = reviewRepository;
        this.wishlistRepository = wishlistRepository;
        this.notificationRepository = notificationRepository;
        this.commissionRepository = commissionRepository;
        this.platformSettingRepository = platformSettingRepository;
        this.complaintRepository = complaintRepository;
        this.contactRepository = contactRepository;
        this.chatRepository = chatRepository;
        this.activityLogRepository = activityLogRepository;
        this.userRepository = userRepository;
        this.hotelRepository = hotelRepository;
        this.bookingRepository = bookingRepository;
    }

    // --- Reviews ---
    public List<Review> getHotelReviews(Long hotelId) {
        return reviewRepository.findByHotelIdOrderByCreatedAtDesc(hotelId);
    }

    public List<Review> getPublicReviews() {
        return reviewRepository.findTop12ByOrderByCreatedAtDesc();
    }

    @Transactional
    public Review addReview(Map<String, Object> req, AuthUserPrincipal principal) {
        Review r = new Review();
        r.setHotelId(Long.parseLong(String.valueOf(req.get("hotel_id"))));
        r.setUserId(principal.getId());
        r.setRating(Integer.parseInt(String.valueOf(req.getOrDefault("rating", 5))));
        r.setComment(String.valueOf(req.getOrDefault("comment", "")));
        return reviewRepository.save(r);
    }

    // --- Wishlists ---
    public List<Map<String, Object>> getMyWishlist(AuthUserPrincipal principal) {
        return wishlistRepository.findByUserIdOrderByCreatedAtDesc(principal.getId()).stream()
                .map(w -> {
                    Hotel h = hotelRepository.findById(w.getHotelId()).orElse(null);
                    Map<String, Object> map = new LinkedHashMap<>();
                    map.put("id", w.getId());
                    map.put("hotel_id", w.getHotelId());
                    if (h != null) {
                        map.put("name", h.getName());
                        map.put("city", h.getCity());
                        map.put("rating", h.getRating());
                    }
                    return map;
                })
                .toList();
    }

    @Transactional
    public Map<String, Object> toggleWishlist(Long hotelId, AuthUserPrincipal principal) {
        Optional<Wishlist> existing = wishlistRepository.findByUserIdAndHotelId(principal.getId(), hotelId);
        if (existing.isPresent()) {
            wishlistRepository.delete(existing.get());
            return Map.of("success", true, "saved", false);
        }
        Wishlist w = new Wishlist();
        w.setUserId(principal.getId());
        w.setHotelId(hotelId);
        wishlistRepository.save(w);
        return Map.of("success", true, "saved", true);
    }

    // --- Notifications ---
    public Map<String, Object> getNotifications(AuthUserPrincipal principal) {
        List<Notification> list = notificationRepository.findByUserIdOrderByCreatedAtDesc(principal.getId());
        long unread = notificationRepository.countByUserIdAndIsReadFalse(principal.getId());
        return Map.of("success", true, "notifications", list, "data", list, "unreadCount", unread);
    }

    @Transactional
    public void markAllNotificationsRead(AuthUserPrincipal principal) {
        List<Notification> list = notificationRepository.findByUserIdOrderByCreatedAtDesc(principal.getId());
        list.forEach(n -> n.setIsRead(true));
        notificationRepository.saveAll(list);
    }

    /** Marks one of the caller's own notifications read; other users' ids look like missing ones (NS-29). */
    @Transactional
    public void markNotificationRead(Long id, AuthUserPrincipal principal) {
        Notification n = notificationRepository.findById(id)
                .filter(found -> principal != null && Objects.equals(found.getUserId(), principal.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification not found"));
        n.setIsRead(true);
        notificationRepository.save(n);
    }

    // --- Support & Chat ---
    public List<ComplaintSuggestion> getTickets(AuthUserPrincipal principal) {
        return principal.isAdmin()
                ? complaintRepository.findAllByOrderByCreatedAtDesc()
                : complaintRepository.findByUserIdOrderByCreatedAtDesc(principal.getId());
    }

    @Transactional
    public ComplaintSuggestion createTicket(Map<String, Object> req, AuthUserPrincipal principal) {
        ComplaintSuggestion c = new ComplaintSuggestion();
        c.setUserId(principal != null ? principal.getId() : null);
        c.setType(String.valueOf(req.getOrDefault("type", "complaint")));
        c.setSubject(String.valueOf(req.getOrDefault("subject", "Support Request")));
        c.setMessage(String.valueOf(req.getOrDefault("message", "")));
        return complaintRepository.save(c);
    }

    @Transactional
    public ContactMessage submitContact(Map<String, Object> req) {
        ContactMessage m = new ContactMessage();
        m.setName(String.valueOf(req.getOrDefault("name", "Visitor")));
        m.setEmail(String.valueOf(req.getOrDefault("email", "")));
        m.setSubject(String.valueOf(req.getOrDefault("subject", "Inquiry")));
        m.setMessage(String.valueOf(req.getOrDefault("message", "")));
        return contactRepository.save(m);
    }

    public List<ChatMessage> getChatHistory(Long userId) {
        return chatRepository.findByUserIdOrderByCreatedAtAsc(userId);
    }

    @Transactional
    public ChatMessage sendChatMessage(Long userId, String sender, String message) {
        ChatMessage m = new ChatMessage();
        m.setUserId(userId);
        m.setSender(sender);
        m.setMessage(message);
        return chatRepository.save(m);
    }

    // --- Platform Settings & Super Admin KPIs ---
    public PlatformSetting getPlatformSettings() {
        return platformSettingRepository.findAll().stream()
                .findFirst()
                .orElseGet(() -> platformSettingRepository.save(new PlatformSetting()));
    }

    @Transactional
    public PlatformSetting updatePlatformSettings(Map<String, Object> req) {
        PlatformSetting ps = getPlatformSettings();
        if (req.get("commission_rate") != null) ps.setCommissionRate(new BigDecimal(String.valueOf(req.get("commission_rate"))));
        if (req.get("support_email") != null) ps.setSupportEmail(String.valueOf(req.get("support_email")));
        if (req.get("maintenance_mode") != null) ps.setMaintenanceMode(Boolean.parseBoolean(String.valueOf(req.get("maintenance_mode"))));
        if (req.get("office_address") != null) ps.setOfficeAddress(String.valueOf(req.get("office_address")));
        if (req.get("contact_phone") != null) ps.setContactPhone(String.valueOf(req.get("contact_phone")));
        ps.setUpdatedAt(Instant.now());
        return platformSettingRepository.save(ps);
    }

    public Map<String, Object> getAdminDashboardStats() {
        long totalUsers = userRepository.findAllByDeletedAtIsNullOrderByCreatedAtDesc().size();
        long totalHotels = hotelRepository.count();
        List<Booking> bookings = bookingRepository.findAll();
        BigDecimal totalRevenue = bookings.stream()
                .map(Booking::getTotalPrice)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCommission = bookings.stream()
                .map(Booking::getCommission)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return Map.of(
                "success", true,
                "data", Map.of(
                        "totalUsers", totalUsers,
                        "totalHotels", totalHotels,
                        "totalBookings", bookings.size(),
                        "totalRevenue", totalRevenue,
                        "totalCommission", totalCommission
                )
        );
    }

    public List<CommissionPayment> getCommissions(AuthUserPrincipal principal) {
        return principal.isAdmin()
                ? commissionRepository.findAllByOrderByCreatedAtDesc()
                : commissionRepository.findByManagerIdOrderByCreatedAtDesc(principal.getId());
    }

    public List<ActivityLog> getActivityLogs() {
        return activityLogRepository.findTop100ByOrderByCreatedAtDesc();
    }

    public List<User> getAllUsers() {
        return userRepository.findAllByDeletedAtIsNullOrderByCreatedAtDesc();
    }

    public static final Set<String> ASSIGNABLE_ROLES = Set.of("USER", "HOTEL_MANAGER", "ADMIN");

    /** Suspends or reactivates a user. Suspension also revokes all of their sessions (NS-10). */
    @Transactional
    public void updateUserStatus(Long userId, boolean active, AuthUserPrincipal actor) {
        if (actor != null && Objects.equals(actor.getId(), userId) && !active) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot suspend your own account");
        }
        User u = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        u.setIsActive(active);
        if (!active) {
            u.bumpTokenVersion();
        }
        userRepository.save(u);
    }

    /**
     * Admin-only role change: the replacement for picking a role at sign-up (NS-03).
     * Revokes the user's sessions so the change can't be outlived by an old token.
     */
    @Transactional
    public User updateUserRole(Long userId, String requestedRole, AuthUserPrincipal actor) {
        String role = requestedRole == null ? "" : requestedRole.trim().toUpperCase();
        if (!ASSIGNABLE_ROLES.contains(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Role must be one of USER, HOTEL_MANAGER, ADMIN");
        }
        if (actor != null && Objects.equals(actor.getId(), userId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot change your own role");
        }
        User u = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (!role.equals(u.getRole())) {
            u.setRole(role);
            u.bumpTokenVersion();
            userRepository.save(u);
        }
        return u;
    }
}
