package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.SmartPlanService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/smart-plan")
public class SmartPlanController {

    private final SmartPlanService smartPlanService;

    public SmartPlanController(SmartPlanService smartPlanService) {
        this.smartPlanService = smartPlanService;
    }

    @PostMapping("/generate")
    public Map<String, Object> generate(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return smartPlanService.generatePlan(req, principal);
    }

    @PostMapping("/extend")
    public Map<String, Object> extend(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return smartPlanService.extendPlan(req, principal);
    }

    @GetMapping("/alternatives")
    public Map<String, Object> alternatives(
            @RequestParam(required = false) String city,
            @RequestParam(defaultValue = "place") String type,
            @RequestParam(required = false) String excludeIds,
            @RequestParam(required = false) BigDecimal maxPrice
    ) {
        List<Long> parsedIds = (excludeIds == null || excludeIds.isBlank())
                ? List.of()
                : Arrays.stream(excludeIds.split(","))
                .map(String::trim)
                .filter(s -> s.matches("\\d+"))
                .map(Long::parseLong)
                .toList();
        return smartPlanService.getAlternatives(city, type, parsedIds, maxPrice);
    }
}
