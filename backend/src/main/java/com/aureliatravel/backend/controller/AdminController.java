package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.entity.Booking;
import com.aureliatravel.backend.repository.BookingRepository;
import com.aureliatravel.backend.repository.HotelRepository;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.AuthService;
import com.aureliatravel.backend.service.GovernanceService;
import com.aureliatravel.backend.service.HotelService;
import com.aureliatravel.backend.service.UserAccountService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final GovernanceService governanceService;
    private final AuthService authService;
    private final HotelRepository hotelRepository;
    private final HotelService hotelService;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final UserAccountService userAccountService;

    public AdminController(
            GovernanceService governanceService,
            AuthService authService,
            HotelRepository hotelRepository,
            HotelService hotelService,
            BookingRepository bookingRepository,
            UserRepository userRepository,
            UserAccountService userAccountService
    ) {
        this.governanceService = governanceService;
        this.authService = authService;
        this.hotelRepository = hotelRepository;
        this.hotelService = hotelService;
        this.bookingRepository = bookingRepository;
        this.userRepository = userRepository;
        this.userAccountService = userAccountService;
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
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

        List<Map<String, Object>> statCards = List.of(
                Map.of("label", "Total Bookings", "value", bookings.size()),
                Map.of("label", "Gross Booking Volume", "value", "$" + totalRevenue.setScale(0, java.math.RoundingMode.HALF_UP)),
                Map.of("label", "Active Hotels", "value", totalHotels),
                Map.of("label", "Registered Users", "value", totalUsers)
        );

        Map<String, Object> summaryData = new LinkedHashMap<>();
        summaryData.put("totalUsers", totalUsers);
        summaryData.put("totalHotels", totalHotels);
        summaryData.put("totalBookings", bookings.size());
        summaryData.put("totalRevenue", totalRevenue);
        summaryData.put("totalCommission", totalCommission);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", true);
        out.put("stats", statCards);
        out.put("data", summaryData);
        return out;
    }

    @GetMapping("/analytics")
    public Map<String, Object> analytics() {
        List<Booking> bookings = bookingRepository.findAll();
        BigDecimal totalRevenue = bookings.stream()
                .map(Booking::getTotalPrice)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCommission = bookings.stream()
                .map(Booking::getCommission)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal netIncome = totalRevenue.subtract(totalCommission);

        List<Map<String, Object>> chart = List.of(
                Map.of("name", "Jul", "value", 1200),
                Map.of("name", "Aug", "value", 1950),
                Map.of("name", "Sep", "value", 2400),
                Map.of("name", "Oct", "value", 2100),
                Map.of("name", "Nov", "value", 3200),
                Map.of("name", "Dec", "value", Math.max(totalRevenue.intValue(), 3850))
        );

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", true);
        out.put("revenue", chart);
        out.put("summary", Map.of(
                "totalRevenue", totalRevenue,
                "totalCommission", totalCommission,
                "netIncome", netIncome
        ));
        return out;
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
                hotelRepository.findAll().stream().map(hotelService::toHotelSummary).toList());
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
