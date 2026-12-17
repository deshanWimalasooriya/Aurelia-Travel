package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.UserBehaviorMonitorService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/profile/preferences")
public class ProfilePreferenceController {

    private final UserBehaviorMonitorService behaviorMonitorService;

    public ProfilePreferenceController(UserBehaviorMonitorService behaviorMonitorService) {
        this.behaviorMonitorService = behaviorMonitorService;
    }

    @GetMapping
    public Map<String, Object> getPreferences(@AuthenticationPrincipal AuthUserPrincipal principal) {
        Map<String, Object> data = behaviorMonitorService.getProfileInsights(principal.getId());
        return Map.of("success", true, "data", data);
    }

    @DeleteMapping
    public Map<String, Object> resetPreferences(@AuthenticationPrincipal AuthUserPrincipal principal) {
        Map<String, Object> data = behaviorMonitorService.resetProfile(principal.getId());
        return Map.of("success", true, "message", "Learned preferences reset to defaults", "data", data);
    }
}
