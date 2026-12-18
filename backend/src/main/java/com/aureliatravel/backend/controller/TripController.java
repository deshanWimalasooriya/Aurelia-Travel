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

    @GetMapping("/me")
    public Map<String, Object> getTripsByStatus(
            @RequestParam(required = false) String status,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.getTripsByStatus(principal, status);
    }

    @PatchMapping("/{id}/rename")
    public Map<String, Object> renameTrip(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        String title = req.get("title") != null ? String.valueOf(req.get("title")) : "";
        return tripService.renameTrip(id, title, principal);
    }

    @PostMapping("/{id}/reuse")
    public Map<String, Object> reuseTrip(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.reuseTrip(id, req, principal);
    }

    @PostMapping("/{id}/start")
    public Map<String, Object> startTrip(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.startTrip(id, principal);
    }

    @PostMapping("/{id}/complete")
    public Map<String, Object> completeTrip(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.completeTrip(id, principal);
    }

    @PatchMapping("/{id}/location")
    public Map<String, Object> updateLocation(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.updateLiveLocation(id, req, principal);
    }

    @PutMapping("/{id}/customize")
    public Map<String, Object> customizeTrip(
            @PathVariable Long id,
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.customizeTrip(id, req, principal);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> deleteTrip(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.deleteTrip(id, principal);
    }

    @PostMapping("/{id}/share")
    public Map<String, Object> shareTrip(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.shareTrip(id, principal);
    }

    @DeleteMapping("/{id}/share")
    public Map<String, Object> unshareTrip(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return tripService.unshareTrip(id, principal);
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
