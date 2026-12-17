package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.GovernanceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/finance")
@PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
public class FinanceController {

    private final GovernanceService governanceService;

    public FinanceController(GovernanceService governanceService) {
        this.governanceService = governanceService;
    }

    @GetMapping("/commissions")
    public Map<String, Object> commissions(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", governanceService.getCommissions(principal));
    }

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        return Map.of(
                "success", true,
                "data", Map.of(
                        "kpis", Map.of(
                                "revenue", Map.of("value", 0, "trend", 0),
                                "bookings", Map.of("value", 0, "trend", 0),
                                "guests", Map.of("value", 0, "trend", 0)
                        ),
                        "chart", List.of()
                )
        );
    }

    @GetMapping("/analytics")
    public Map<String, Object> analytics() {
        return Map.of(
                "success", true,
                "data", Map.of(
                        "revenue", List.of(),
                        "byHotel", List.of(),
                        "byStatus", List.of(),
                        "summary", Map.of("totalBookings", 0, "totalRevenue", 0, "totalCommission", 0, "netIncome", 0),
                        "hotelFinancials", List.of()
                )
        );
    }
}
