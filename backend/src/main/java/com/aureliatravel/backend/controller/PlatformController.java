package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.entity.ContactMessage;
import com.aureliatravel.backend.repository.ContactMessageRepository;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.repository.ReviewRepository;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.service.AuthService;
import com.aureliatravel.backend.service.GovernanceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/platform")
public class PlatformController {

    private final GovernanceService governanceService;
    private final UserRepository userRepository;
    private final HotelRepository hotelRepository;
    private final ContactMessageRepository contactRepository;
    private final ReviewRepository reviewRepository;
    private final AuthService authService;

    public PlatformController(
            GovernanceService governanceService,
            UserRepository userRepository,
            HotelRepository hotelRepository,
            ContactMessageRepository contactRepository,
            ReviewRepository reviewRepository,
            AuthService authService
    ) {
        this.governanceService = governanceService;
        this.userRepository = userRepository;
        this.hotelRepository = hotelRepository;
        this.contactRepository = contactRepository;
        this.reviewRepository = reviewRepository;
        this.authService = authService;
    }

    @GetMapping({"/settings", "/public", "/settings/public"})
    public Map<String, Object> getSettings() {
        var ps = governanceService.getPlatformSettings();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", ps.getId());
        payload.put("commission_rate", ps.getCommissionRate());
        payload.put("support_email", ps.getSupportEmail());
        payload.put("maintenance_mode", ps.getMaintenanceMode());
        payload.put("office_address", ps.getOfficeAddress());
        payload.put("contact_phone", ps.getContactPhone());
        payload.put("facebook_url", ps.getFacebookUrl());
        payload.put("twitter_url", ps.getTwitterUrl());
        payload.put("instagram_url", ps.getInstagramUrl());
        payload.put("supportEmail", ps.getSupportEmail());
        payload.put("officeAddress", ps.getOfficeAddress());
        payload.put("contactPhone", ps.getContactPhone());
        return Map.of("success", true, "data", payload);
    }

    @GetMapping("/stats/public")
    public Map<String, Object> getPublicStats() {
        long usersCount = userRepository.count();
        long hotelsCount = hotelRepository.count();
        return Map.of(
                "success", true,
                "data", Map.of(
                        "users", Math.max(usersCount, 120L),
                        "hotels", hotelsCount
                )
        );
    }

    @PutMapping("/settings")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> updateSettings(@RequestBody Map<String, Object> req) {
        return Map.of("success", true, "data", governanceService.updatePlatformSettings(req));
    }

    // --- Support Inbox & Contact Messages ---
    @PostMapping("/contact")
    public Map<String, Object> submitContact(@RequestBody Map<String, Object> req) {
        Map<String, Object> normalized = new LinkedHashMap<>(req);
        if (req.get("fullName") != null && req.get("name") == null) {
            normalized.put("name", req.get("fullName"));
        }
        return Map.of("success", true, "data", governanceService.submitContact(normalized));
    }

    @GetMapping("/messages")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> listMessages() {
        List<ContactMessage> messages = contactRepository.findAllByOrderByCreatedAtDesc();
        long unreadCount = messages.stream().filter(m -> "unread".equalsIgnoreCase(m.getStatus())).count();
        return Map.of("success", true, "data", messages, "unreadCount", unreadCount);
    }

    @PutMapping("/messages/{id}/read")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> markMessageRead(@PathVariable Long id) {
        contactRepository.findById(id).ifPresent(m -> {
            m.setStatus("read");
            contactRepository.save(m);
        });
        return Map.of("success", true);
    }

    @DeleteMapping("/messages/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> deleteMessage(@PathVariable Long id) {
        contactRepository.deleteById(id);
        return Map.of("success", true);
    }

    // --- Admin Platform Endpoints Consumed by Super Admin Panel ---
    @GetMapping("/logs")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> logs() {
        return Map.of("success", true, "data", governanceService.getActivityLogs());
    }

    @GetMapping("/finance")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> finance() {
        return Map.of("success", true, "data", List.of());
    }

    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> users() {
        return Map.of("success", true, "data",
                governanceService.getAllUsers().stream().map(authService::toSafeUserMap).toList());
    }

    @GetMapping("/reviews")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> reviews() {
        return Map.of("success", true, "data", reviewRepository.findTop12ByOrderByCreatedAtDesc());
    }

    @DeleteMapping("/reviews/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> deleteReview(@PathVariable Long id) {
        reviewRepository.deleteById(id);
        return Map.of("success", true);
    }
}
