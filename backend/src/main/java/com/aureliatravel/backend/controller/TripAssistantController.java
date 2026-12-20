package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.assistant.TripAssistantService;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** A traveller's conversation with the assistant about one of their trips. */
@RestController
@RequestMapping("/api/assistant/trips/{tripId}/messages")
public class TripAssistantController {

    public record MessageRequest(String message) {}

    private final TripAssistantService assistant;

    public TripAssistantController(TripAssistantService assistant) {
        this.assistant = assistant;
    }

    @GetMapping
    public Map<String, Object> conversation(@PathVariable Long tripId,
                                            @AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", assistant.conversation(tripId, principal));
    }

    @PostMapping
    public Map<String, Object> send(@PathVariable Long tripId, @RequestBody MessageRequest request,
                                    @AuthenticationPrincipal AuthUserPrincipal principal) {
        return Map.of("success", true, "data", assistant.send(tripId, request.message(), principal));
    }

    @DeleteMapping
    public Map<String, Object> clear(@PathVariable Long tripId,
                                     @AuthenticationPrincipal AuthUserPrincipal principal) {
        assistant.clear(tripId, principal);
        return Map.of("success", true, "message", "Conversation deleted");
    }
}
