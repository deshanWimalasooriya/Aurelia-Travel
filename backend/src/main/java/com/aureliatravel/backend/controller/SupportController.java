package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.GovernanceService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/support")
public class SupportController {

    private final GovernanceService governanceService;

    public SupportController(GovernanceService governanceService) {
        this.governanceService = governanceService;
    }

    @GetMapping("/tickets")
    public Map<String, Object> listTickets(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", governanceService.getTickets(principal));
    }

    @PostMapping("/tickets")
    public Map<String, Object> createTicket(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        return Map.of("success", true, "data", governanceService.createTicket(req, principal));
    }

    @PostMapping("/contact")
    public Map<String, Object> submitContact(@RequestBody Map<String, Object> req) {
        return Map.of("success", true, "data", governanceService.submitContact(req));
    }
}
