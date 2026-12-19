package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.repository.BookingRepository;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.AuthService;
import com.aureliatravel.backend.service.GovernanceService;
import com.aureliatravel.backend.service.HotelService;
import com.aureliatravel.backend.service.PlatformStatsService;
import com.aureliatravel.backend.service.UserAccountService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final GovernanceService governanceService;
    private final AuthService authService;
    private final HotelRepository hotelRepository;
    private final HotelService hotelService;
    private final BookingRepository bookingRepository;
    private final PlatformStatsService platformStatsService;
    private final UserAccountService userAccountService;

    public AdminController(
            GovernanceService governanceService,
            AuthService authService,
            HotelRepository hotelRepository,
            HotelService hotelService,
            BookingRepository bookingRepository,
            PlatformStatsService platformStatsService,
            UserAccountService userAccountService
    ) {
        this.governanceService = governanceService;
        this.authService = authService;
        this.hotelRepository = hotelRepository;
        this.hotelService = hotelService;
        this.bookingRepository = bookingRepository;
        this.platformStatsService = platformStatsService;
        this.userAccountService = userAccountService;
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return platformStatsService.stats();
    }

    @GetMapping("/analytics")
    public Map<String, Object> analytics() {
        return platformStatsService.analytics(Instant.now());
    }

    @GetMapping("/users")
    public Map<String, Object> users() {
        return Map.of("success", true, "data",
                governanceService.getAllUsers().stream().map(authService::toSafeUserMap).toList());
    }

    @PostMapping("/users")
    public Map<String, Object> createUser(@RequestBody Map<String, Object> req) {
        return Map.of("success", true, "data", authService.toSafeUserMap(userAccountService.createByAdmin(req)));
    }

    @PutMapping("/users/{id}")
    public Map<String, Object> updateUser(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data",
                authService.toSafeUserMap(userAccountService.updateByAdmin(id, req, principal)));
    }

    @DeleteMapping("/users/{id}")
    public Map<String, Object> deleteUser(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        userAccountService.deleteByAdmin(id, principal);
        return Map.of("success", true);
    }

    @PutMapping("/users/{id}/status")
    public Map<String, Object> updateUserStatus(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        boolean active = Boolean.parseBoolean(String.valueOf(req.getOrDefault("is_active", true)));
        governanceService.updateUserStatus(id, active, principal);
        return Map.of("success", true);
    }

    @PutMapping("/users/{id}/role")
    public Map<String, Object> updateUserRole(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        Object role = req.get("role");
        return Map.of("success", true, "data",
                authService.toSafeUserMap(governanceService.updateUserRole(id, role == null ? null : String.valueOf(role), principal)));
    }

    @GetMapping("/hotels")
    public Map<String, Object> hotels() {
        return Map.of("success", true, "data",
                hotelRepository.findAll().stream().map(hotelService::toHotelDetails).toList());
    }

    /** Approve, reject or re-queue a hotel; only approved and active hotels are public (NS-24). */
    @PutMapping("/hotels/{id}/status")
    public Map<String, Object> updateHotelStatus(@PathVariable Long id, @RequestBody Map<String, Object> req) {
        Object status = req.get("status");
        return hotelService.updateHotelStatus(id, status == null ? null : String.valueOf(status));
    }

    @GetMapping("/bookings")
    public Map<String, Object> bookings() {
        return Map.of("success", true, "data", bookingRepository.findAll());
    }

    @GetMapping("/logs")
    public Map<String, Object> logs() {
        return Map.of("success", true, "data", governanceService.getActivityLogs());
    }
}
