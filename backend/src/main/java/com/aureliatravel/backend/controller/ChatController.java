package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.entity.ChatMessage;
import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.ChatMessageRepository;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.GovernanceService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    static final int MAX_MESSAGE_LENGTH = 2000;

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
        List<ChatMessage> list = principal != null ? governanceService.openChatThread(principal.getId(), false) : List.of();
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
        Map<Long, Integer> unreadByUser = new HashMap<>();
        all.sort(Comparator.comparing(ChatMessage::getCreatedAt).reversed());
        for (ChatMessage msg : all) {
            latestByUser.putIfAbsent(msg.getUserId(), msg);
            if (Boolean.FALSE.equals(msg.getIsRead()) && "user".equalsIgnoreCase(msg.getSender())) {
                unreadByUser.merge(msg.getUserId(), 1, Integer::sum);
            }
        }
        List<Map<String, Object>> threads = new ArrayList<>();
        for (Map.Entry<Long, ChatMessage> entry : latestByUser.entrySet()) {
            User u = userRepository.findByIdAndDeletedAtIsNull(entry.getKey()).orElse(null);
            ChatMessage last = entry.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("user_id", entry.getKey());
            row.put("username", u != null ? (u.getFirstName() + " " + u.getLastName()).trim() : "Traveler #" + entry.getKey());
            row.put("email", u != null ? u.getEmail() : "");
            row.put("role", u != null ? u.getRole() : null);
            row.put("profile_image", u != null ? u.getAvatarUrl() : null);
            row.put("unread_count", unreadByUser.getOrDefault(entry.getKey(), 0));
            row.put("last_message", last.getMessage());
            row.put("message", last.getMessage());
            row.put("created_at", last.getCreatedAt());
            row.put("updated_at", last.getCreatedAt());
            threads.add(row);
        }
        return Map.of("success", true, "data", threads);
    }

    /** A user's support thread: readable by that user and by admins only (NS-07). */
    @GetMapping("/{userId}")
    public Map<String, Object> history(
            @PathVariable Long userId,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        if (principal == null || (!principal.isAdmin() && !userId.equals(principal.getId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only read your own conversation");
        }
        boolean asAdmin = principal.isAdmin() && !userId.equals(principal.getId());
        return Map.of("success", true, "data", governanceService.openChatThread(userId, asAdmin));
    }

    @PostMapping
    public Map<String, Object> send(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal AuthUserPrincipal principal
    ) {
        if (principal == null) {
            return Map.of("success", false, "message", "Login required to send chat messages");
        }
        // NS-07: only admins reply into another user's thread; everyone else writes to their own.
        Long targetUserId = principal.getId();
        if (principal.isAdmin() && req.get("user_id") != null) {
            try {
                targetUserId = Long.parseLong(String.valueOf(req.get("user_id")));
            } catch (NumberFormatException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid user_id");
            }
        }
        String sender = principal.isAdmin() ? "admin" : "user";
        String message = String.valueOf(req.getOrDefault("message", "")).trim();
        if (message.isEmpty() || message.length() > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message must be 1-" + MAX_MESSAGE_LENGTH + " characters");
        }
        return Map.of("success", true, "data", governanceService.sendChatMessage(targetUserId, sender, message));
    }
}
