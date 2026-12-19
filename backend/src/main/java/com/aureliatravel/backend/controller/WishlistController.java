package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.GovernanceService;
import com.aureliatravel.backend.service.HotelService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/wishlist")
public class WishlistController {

    private final GovernanceService governanceService;
    private final HotelService hotelService;

    public WishlistController(GovernanceService governanceService, HotelService hotelService) {
        this.governanceService = governanceService;
        this.hotelService = hotelService;
    }

    /** The saved hotels themselves, so the same cards as in search can show them. */
    @GetMapping
    public Map<String, Object> myWishlist(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", hotelService.publicSummaries(governanceService.getWishlistHotelIds(principal)));
    }

    @PostMapping("/toggle")
    public Map<String, Object> toggle(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        long hotelId;
        try {
            hotelId = Long.parseLong(String.valueOf(req.get("hotel_id")));
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "hotel_id is required");
        }
        return governanceService.toggleWishlist(hotelId, principal);
    }

    @DeleteMapping
    public Map<String, Object> clear(@AuthenticationPrincipal AuthUserPrincipal principal) {
        governanceService.clearWishlist(principal);
        return Map.of("success", true);
    }
}
