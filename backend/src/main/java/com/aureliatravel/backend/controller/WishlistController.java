package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.GovernanceService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/wishlist")
public class WishlistController {

    private final GovernanceService governanceService;

    public WishlistController(GovernanceService governanceService) {
        this.governanceService = governanceService;
    }

    @GetMapping
    public Map<String, Object> myWishlist(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", governanceService.getMyWishlist(principal));
    }

    @PostMapping("/toggle")
    public Map<String, Object> toggle(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        Long hotelId = Long.parseLong(String.valueOf(req.get("hotel_id")));
        return governanceService.toggleWishlist(hotelId, principal);
    }
}
