package com.aureliatravel.backend.controller;

import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public Map<String, Object> register(@RequestBody Map<String, Object> req, HttpServletResponse response) {
        return authService.register(req, response);
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, Object> req, HttpServletResponse response) {
        return authService.login(req, response);
    }

    @PostMapping("/google")
    public Map<String, Object> google(@RequestBody Map<String, Object> req, HttpServletResponse response) {
        return authService.googleLogin(req, response);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(@AuthenticationPrincipal AuthUserPrincipal principal, HttpServletResponse response) {
        return authService.logout(principal, response);
    }

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return authService.currentUser(principal);
    }

    @PostMapping("/2fa/generate")
    public Map<String, Object> generate2fa(@AuthenticationPrincipal AuthUserPrincipal principal) {
        return authService.generate2fa(principal);
    }

    @PostMapping("/2fa/verify-enable")
    public Map<String, Object> verifyEnable2fa(
            @AuthenticationPrincipal AuthUserPrincipal principal,
            @RequestBody Map<String, Object> req
    ) {
        return authService.verifyEnable2fa(principal, code(req));
    }

    @PostMapping("/2fa/disable")
    public Map<String, Object> disable2fa(
            @AuthenticationPrincipal AuthUserPrincipal principal,
            @RequestBody Map<String, Object> req
    ) {
        return authService.disable2fa(principal, String.valueOf(req.getOrDefault("password", "")), code(req));
    }

    /**
     * Second login step. Needs the 2FA ticket from /login (body field {@code twoFactorToken} or the
     * aurelia_2fa cookie); a user id or email alone is no longer accepted.
     */
    @PostMapping("/verify-2fa-login")
    public Map<String, Object> verifyLogin2fa(
            @RequestBody Map<String, Object> req,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        return authService.verifyLogin2fa(AuthService.resolveTwoFactorToken(req, request), code(req), response);
    }

    /** The frontend sends the 6-digit code as "token" on some screens and "code" on others. */
    private static String code(Map<String, Object> req) {
        Object val = req.get("code") != null ? req.get("code") : req.get("token");
        return val == null ? "" : String.valueOf(val);
    }

    @PostMapping("/change-password")
    public Map<String, Object> changePassword(
            @AuthenticationPrincipal AuthUserPrincipal principal,
            @RequestBody Map<String, Object> req,
            HttpServletResponse response
    ) {
        return authService.changePassword(
                principal,
                String.valueOf(req.getOrDefault("currentPassword", "")),
                String.valueOf(req.getOrDefault("newPassword", "")),
                response
        );
    }

    @GetMapping("/verify-email/{token}")
    public Map<String, Object> verifyEmail(@PathVariable String token) {
        return authService.verifyEmail(token);
    }

    @PostMapping("/resend-verification")
    public Map<String, Object> resendVerification() {
        return Map.of("success", true, "message", "Verification email dispatched");
    }

    @PostMapping("/forgot-password")
    public Map<String, Object> forgotPassword(@RequestBody Map<String, Object> req) {
        return authService.forgotPassword(String.valueOf(req.getOrDefault("email", "")));
    }

    @PostMapping("/verify-reset-code")
    public Map<String, Object> verifyResetCode(@RequestBody Map<String, Object> req) {
        return authService.verifyResetCode(
                String.valueOf(req.getOrDefault("email", "")),
                String.valueOf(req.getOrDefault("code", ""))
        );
    }

    @PostMapping("/reset-password")
    public Map<String, Object> resetPassword(@RequestBody Map<String, Object> req) {
        return authService.resetPassword(
                String.valueOf(req.getOrDefault("email", "")),
                String.valueOf(req.getOrDefault("code", "")),
                String.valueOf(req.getOrDefault("newPassword", req.getOrDefault("password", "")))
        );
    }
}
