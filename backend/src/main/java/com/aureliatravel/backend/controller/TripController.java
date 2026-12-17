package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.TripService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/trips")
public class TripController {

    private final TripService tripService;

    public TripController(TripService tripService) {
        this.tripService = tripService;
    }

    @PostMapping("/save")
    public Map<String, Object> saveTrip(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.saveTrip(req, principal);
    }

    @GetMapping("/my-trips")
    public Map<String, Object> myTrips(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return tripService.getMyTrips(principal);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteTrip(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.deleteTrip(id, principal);
    }

    @GetMapping("/shared/{uuid}")
    public Map<String, Object> sharedTrip(@PathVariable String uuid) {
        return tripService.getSharedTrip(uuid);
    }

    @PostMapping("/feedback")
    public Map<String, Object> feedback(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.recordFeedback(req, principal);
    }
}
