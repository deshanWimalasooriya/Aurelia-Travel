package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.ImageUrlPolicy;
import com.aureliatravel.backend.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {

    /** NS-28: image URL allow-list; defaults apply when not injected (unit tests). */
    private ImageUrlPolicy imageUrlPolicy = ImageUrlPolicy.defaults();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setImageUrlPolicy(ImageUrlPolicy imageUrlPolicy) {
        this.imageUrlPolicy = imageUrlPolicy;
    }

    private final UserRepository userRepository;
    private final AuthService authService;

    public UserController(UserRepository userRepository, AuthService authService) {
        this.userRepository = userRepository;
        this.authService = authService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> listUsers() {
        List<Map<String, Object>> users = userRepository.findAllByDeletedAtIsNullOrderByCreatedAtDesc().stream()
                .map(authService::toSafeUserMap)
                .toList();
        return Map.of("success", true, "data", users);
    }

    @GetMapping("/profile")
    public Map<String, Object> getProfile(@AuthenticationPrincipal AuthUserPrincipal principal) {
        User user = userRepository.findByIdAndDeletedAtIsNull(principal.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return Map.of("success", true, "data", authService.toSafeUserMap(user));
    }

    /**
     * Self-service partner sign-up used by the property onboarding page. Safe to offer because a
     * new manager's hotels stay hidden until an admin approves them (NS-24) and managers can only
     * change their own hotels and rooms (NS-04). Admin role changes go through /api/admin.
     */
    @PutMapping("/upgrade-to-manager")
    public Map<String, Object> upgradeToManager(@AuthenticationPrincipal AuthUserPrincipal principal) {
        User user = userRepository.findByIdAndDeletedAtIsNull(principal.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if ("USER".equals(user.getRole())) {
            user.setRole("HOTEL_MANAGER");
            userRepository.save(user);
        }
        return Map.of("success", true, "data", authService.toSafeUserMap(user));
    }

    @PutMapping("/profile")
    public Map<String, Object> updateProfile(
            @AuthenticationPrincipal AuthUserPrincipal principal,
            @RequestBody Map<String, Object> req
    ) {
        User user = userRepository.findByIdAndDeletedAtIsNull(principal.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (req.get("first_name") != null) user.setFirstName(String.valueOf(req.get("first_name")));
        if (req.get("last_name") != null) user.setLastName(String.valueOf(req.get("last_name")));
        if (req.get("phone") != null) user.setPhone(String.valueOf(req.get("phone")));
        if (req.get("country") != null) user.setCountry(String.valueOf(req.get("country")));
        if (req.get("avatar_url") != null) {
            user.setAvatarUrl(imageUrlPolicy.requireAllowed(String.valueOf(req.get("avatar_url")), "avatar_url"));
        }
        userRepository.save(user);
        return Map.of("success", true, "data", authService.toSafeUserMap(user));
    }
}
