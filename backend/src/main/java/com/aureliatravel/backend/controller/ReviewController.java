package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.GovernanceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/reviews")
public class ReviewController {

    private final GovernanceService governanceService;

    public ReviewController(GovernanceService governanceService) {
        this.governanceService = governanceService;
    }

    @GetMapping("/public")
    public Map<String, Object> publicReviews() {
        return Map.of("success", true, "data", governanceService.getPublicReviews());
    }

    @GetMapping("/hotel/{hotelId}")
    public Map<String, Object> hotelReviews(@PathVariable Long hotelId) {
        return Map.of("success", true, "data", governanceService.getHotelReviews(hotelId));
    }

    @GetMapping("/manager")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> managerReviews(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", governanceService.getManagerReviews(principal));
    }

    @GetMapping("/my-reviews")
    public Map<String, Object> myReviews(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", governanceService.getMyReviews(principal));
    }

    @PostMapping
    public Map<String, Object> createReview(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", governanceService.addReview(req, principal));
    }

    @PutMapping("/{id}/reply")
    @PreAuthorize("hasAnyRole('HOTEL_MANAGER','ADMIN')")
    public Map<String, Object> reply(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", governanceService.replyToReview(id, req.get("reply"), principal));
    }
}
