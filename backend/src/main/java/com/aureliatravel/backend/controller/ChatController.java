package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.entity.ChatMessage;
import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.ChatMessageRepository;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.GovernanceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final GovernanceService governanceService;
    private final ChatMessageRepository chatRepository;
    private final UserRepository userRepository;

    public ChatController(
            GovernanceService governanceService,
            ChatMessageRepository chatRepository,
            UserRepository userRepository
    ) {
        this.governanceService = governanceService;
        this.chatRepository = chatRepository;
        this.userRepository = userRepository;
    }

    @GetMapping
    public Map<String, Object> myHistory(@AuthenticationPrincipal AuthUserPrincipal principal) {
        List<ChatMessage> list = principal != null ? governanceService.getChatHistory(principal.getId()) : List.of();
        return Map.of("success", true, "data", list);
    }

    @GetMapping({"/unread-count", "/unread"})
    public Map<String, Object> unreadCount(@AuthenticationPrincipal AuthUserPrincipal principal) {
        if (principal == null) {
            return Map.of("success", true, "count", 0, "unreadCount", 0);
        }
        try {
            long unread;
            if (principal.isAdmin()) {
                unread = chatRepository.findAll().stream()
                        .filter(m -> Boolean.FALSE.equals(m.getIsRead()) && "user".equalsIgnoreCase(m.getSender()))
                        .count();
            } else {
                unread = governanceService.getChatHistory(principal.getId()).stream()
                        .filter(m -> Boolean.FALSE.equals(m.getIsRead()) && !"user".equalsIgnoreCase(m.getSender()))
                        .count();
            }
            return Map.of("success", true, "count", unread, "unreadCount", unread);
        } catch (Exception ex) {
            return Map.of("success", true, "count", 0, "unreadCount", 0);
        }
    }

    @GetMapping("/active")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> activeConversations() {
        List<ChatMessage> all = chatRepository.findAll();
        Map<Long, ChatMessage> latestByUser = new LinkedHashMap<>();
        all.sort(Comparator.comparing(ChatMessage::getCreatedAt).reversed());
        for (ChatMessage msg : all) {
            latestByUser.putIfAbsent(msg.getUserId(), msg);
        }
        List<Map<String, Object>> threads = new ArrayList<>();
        for (Map.Entry<Long, ChatMessage> entry : latestByUser.entrySet()) {
            User u = userRepository.findByIdAndDeletedAtIsNull(entry.getKey()).orElse(null);
            ChatMessage last = entry.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("user_id", entry.getKey());
            row.put("username", u != null ? (u.getFirstName() + " " + u.getLastName()).trim() : "Traveler #" + entry.getKey());
            row.put("email", u != null ? u.getEmail() : "");
            row.put("last_message", last.getMessage());
            row.put("updated_at", last.getCreatedAt());
            threads.add(row);
        }
        return Map.of("success", true, "data", threads);
    }

    @GetMapping("/{userId}")
    public Map<String, Object> history(@PathVariable Long userId) {
        return Map.of("success", true, "data", governanceService.getChatHistory(userId));
    }

    @PostMapping
    public Map<String, Object> send(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        if (principal == null) {
            return Map.of("success", false, "message", "Login required to send chat messages");
        }
        Long targetUserId = req.get("user_id") != null
                ? Long.parseLong(String.valueOf(req.get("user_id")))
                : principal.getId();
        String sender = principal.isAdmin() ? "admin" : "user";
        String message = String.valueOf(req.getOrDefault("message", ""));
        return Map.of("success", true, "data", governanceService.sendChatMessage(targetUserId, sender, message));
    }
}
