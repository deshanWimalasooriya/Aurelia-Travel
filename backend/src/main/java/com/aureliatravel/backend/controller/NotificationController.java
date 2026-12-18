package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.GovernanceService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final GovernanceService governanceService;

    public NotificationController(GovernanceService governanceService) {
        this.governanceService = governanceService;
    }

    @GetMapping
    public Map<String, Object> list(@AuthenticationPrincipal AuthUserPrincipal principal) {
        if (principal == null) {
            return Map.of("success", true, "notifications", java.util.List.of(), "data", java.util.List.of(), "unreadCount", 0);
        }
        return governanceService.getNotifications(principal);
    }

    @PutMapping("/{id}/read")
    public Map<String, Object> markRead(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        governanceService.markNotificationRead(id, principal);
        return Map.of("success", true);
    }

    @PutMapping("/read-all")
    public Map<String, Object> markAllRead(@AuthenticationPrincipal AuthUserPrincipal principal) {
        governanceService.markAllNotificationsRead(principal);
        return Map.of("success", true);
    }
}
