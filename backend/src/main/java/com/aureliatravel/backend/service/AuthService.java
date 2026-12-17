package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.JwtService;
import com.aureliatravel.backend.security.TotpService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Handles registration, login, Google OAuth verification, TOTP 2FA, cookies, and password resets.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TotpService totpService;
    private final RestClient restClient;
    private final String googleClientId;
    private final String cookieName;
    private final boolean cookieSecure;
    private final long expirationMs;
    private final SecureRandom random = new SecureRandom();

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            TotpService totpService,
            @Qualifier("genericRestClient") RestClient restClient,
            @Value("${aurelia.google.client-id:}") String googleClientId,
            @Value("${aurelia.jwt.cookie-name:token}") String cookieName,
            @Value("${aurelia.jwt.cookie-secure:false}") boolean cookieSecure,
            @Value("${aurelia.jwt.expiration-ms:604800000}") long expirationMs
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.totpService = totpService;
        this.restClient = restClient;
        this.googleClientId = googleClientId;
        this.cookieName = cookieName;
        this.cookieSecure = cookieSecure;
        this.expirationMs = expirationMs;
    }

    @Transactional
    public Map<String, Object> register(Map<String, Object> req, HttpServletResponse response) {
        String email = str(req.get("email")).toLowerCase();
        String password = str(req.get("password"));
        String username = str(req.get("username"));
        String firstName = str(req.get("first_name"), str(req.get("firstName"), !username.isBlank() ? username.split("\\s+")[0] : "Traveler"));
        String lastName = str(req.get("last_name"), str(req.get("lastName"), username.contains(" ") ? username.substring(username.indexOf(' ') + 1) : ""));
        String role = AuthUserPrincipal.normalizeRole(str(req.get("role"), "USER"));

        if (email.isBlank() || password.length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid email and password (min 6 chars) are required");
        }
        if (userRepository.existsByEmailAndDeletedAtIsNull(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setFirstName(firstName);
        user.setLastName(lastName.isBlank() ? "Guest" : lastName);
        user.setPhone(str(req.get("phone")));
        user.setCountry(str(req.get("country"), "Sri Lanka"));
        user.setRole("ADMIN".equals(role) ? "USER" : role);
        user.setIsVerified(true);
        user.setVerificationToken(UUID.randomUUID().toString());
        user = userRepository.save(user);

        String token = issueCookieAndToken(user, response);
        return authSuccessPayload(user, token, "Account registered successfully");
    }

    public Map<String, Object> login(Map<String, Object> req, HttpServletResponse response) {
        String email = str(req.get("email")).toLowerCase();
        String password = str(req.get("password"));

        User user = userRepository.findByEmailAndDeletedAtIsNull(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        if (Boolean.FALSE.equals(user.getIsActive())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account is suspended");
        }
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        if (Boolean.TRUE.equals(user.getIsTwoFactorEnabled())) {
            return Map.of(
                    "success", true,
                    "requires2FA", true,
                    "userId", user.getId(),
                    "message", "2FA verification required"
            );
        }

        String token = issueCookieAndToken(user, response);
        return authSuccessPayload(user, token, "Login successful");
    }

    @Transactional
    public Map<String, Object> googleLogin(Map<String, Object> req, HttpServletResponse response) {
        String credential = str(req.get("credential"), str(req.get("token")));
        if (credential.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Google ID token is required");
        }

        Map<String, Object> tokenInfo;
        try {
            tokenInfo = restClient.get()
                    .uri("https://oauth2.googleapis.com/tokeninfo?id_token=" + credential)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Failed to verify Google token");
        }

        if (tokenInfo == null || tokenInfo.get("email") == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Google token");
        }

        String aud = str(tokenInfo.get("aud"));
        if (googleClientId != null && !googleClientId.isBlank() && !googleClientId.equals(aud)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token audience mismatch");
        }

        String email = str(tokenInfo.get("email")).toLowerCase();
        String firstName = str(tokenInfo.get("given_name"), "Traveler");
        String lastName = str(tokenInfo.get("family_name"), "");
        String picture = str(tokenInfo.get("picture"));
        String sub = str(tokenInfo.get("sub"));

        User user = userRepository.findByEmailAndDeletedAtIsNull(email).orElseGet(() -> {
            User created = new User();
            created.setEmail(email);
            created.setFirstName(firstName);
            created.setLastName(lastName.isBlank() ? "User" : lastName);
            created.setAvatarUrl(picture);
            created.setGoogleId(sub);
            created.setRole("USER");
            created.setIsVerified(true);
            return userRepository.save(created);
        });

        if (user.getGoogleId() == null && !sub.isBlank()) {
            user.setGoogleId(sub);
            if (user.getAvatarUrl() == null && !picture.isBlank()) {
                user.setAvatarUrl(picture);
            }
            userRepository.save(user);
        }

        String token = issueCookieAndToken(user, response);
        return authSuccessPayload(user, token, "Google login successful");
    }

    public Map<String, Object> logout(HttpServletResponse response) {
        Cookie cookie = new Cookie(cookieName, "");
        cookie.setHttpOnly(true);
        cookie.setSecure(cookieSecure);
        cookie.setPath("/");
        cookie.setMaxAge(0);
        response.addCookie(cookie);
        return Map.of("success", true, "message", "Logged out successfully");
    }

    public Map<String, Object> currentUser(AuthUserPrincipal principal) {
        if (principal == null) {
            Map<String, Object> unauth = new LinkedHashMap<>();
            unauth.put("success", false);
            unauth.put("authenticated", false);
            unauth.put("data", null);
            return unauth;
        }
        return userRepository.findByIdAndDeletedAtIsNull(principal.getId())
                .map(user -> {
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("success", true);
                    body.put("authenticated", true);
                    body.put("data", toSafeUserMap(user));
                    body.put("user", toSafeUserMap(user));
                    return body;
                })
                .orElseGet(() -> {
                    Map<String, Object> unauth = new LinkedHashMap<>();
                    unauth.put("success", false);
                    unauth.put("authenticated", false);
                    unauth.put("data", null);
                    return unauth;
                });
    }

    @Transactional
    public Map<String, Object> generate2fa(AuthUserPrincipal principal) {
        User user = requireUser(principal);
        String secret = totpService.generateBase32Secret();
        user.setTwoFactorSecret(secret);
        userRepository.save(user);
        return Map.of(
                "success", true,
                "secret", secret,
                "otpauthUrl", totpService.buildOtpAuthUri(user.getEmail(), secret)
        );
    }

    @Transactional
    public Map<String, Object> verifyEnable2fa(AuthUserPrincipal principal, String code) {
        User user = requireUser(principal);
        if (!totpService.verifyCode(user.getTwoFactorSecret(), code)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid 2FA verification code");
        }
        user.setIsTwoFactorEnabled(true);
        userRepository.save(user);
        return Map.of("success", true, "message", "Two-factor authentication enabled");
    }

    public Map<String, Object> verifyLogin2faByEmailOrId(Long userId, String email, String code, HttpServletResponse response) {
        User user = userId != null
                ? userRepository.findByIdAndDeletedAtIsNull(userId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"))
                : userRepository.findByEmailAndDeletedAtIsNull(email.toLowerCase())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (!totpService.verifyCode(user.getTwoFactorSecret(), code)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid 2FA code");
        }
        String token = issueCookieAndToken(user, response);
        return authSuccessPayload(user, token, "2FA verification successful");
    }

    @Transactional
    public Map<String, Object> verifyEmail(String token) {
        User user = userRepository.findByVerificationToken(token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid verification token"));
        user.setIsVerified(true);
        user.setVerificationToken(null);
        userRepository.save(user);
        return Map.of("success", true, "message", "Email verified successfully");
    }

    @Transactional
    public Map<String, Object> forgotPassword(String email) {
        userRepository.findByEmailAndDeletedAtIsNull(email.toLowerCase()).ifPresent(user -> {
            String otp = String.format("%06d", random.nextInt(1_000_000));
            user.setResetOtp(otp);
            user.setResetOtpExpiry(Instant.now().plusSeconds(900));
            userRepository.save(user);
        });
        return Map.of("success", true, "message", "If that email exists, a reset code has been generated");
    }

    public Map<String, Object> verifyResetCode(String email, String code) {
        User user = userRepository.findByEmailAndDeletedAtIsNull(email.toLowerCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid reset code"));
        if (user.getResetOtp() == null || !user.getResetOtp().equals(code)
                || user.getResetOtpExpiry() == null || user.getResetOtpExpiry().isBefore(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expired or invalid reset code");
        }
        return Map.of("success", true, "message", "Code verified");
    }

    @Transactional
    public Map<String, Object> resetPassword(String email, String code, String newPassword) {
        verifyResetCode(email, code);
        if (newPassword == null || newPassword.length() < 6) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least 6 characters");
        }
        User user = userRepository.findByEmailAndDeletedAtIsNull(email.toLowerCase()).orElseThrow();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setResetOtp(null);
        user.setResetOtpExpiry(null);
        userRepository.save(user);
        return Map.of("success", true, "message", "Password reset successful");
    }

    private String issueCookieAndToken(User user, HttpServletResponse response) {
        String token = jwtService.generateToken(
                user.getId(), user.getEmail(), user.getRole(), user.getFirstName(), user.getLastName()
        );
        Cookie cookie = new Cookie(cookieName, token);
        cookie.setHttpOnly(true);
        cookie.setSecure(cookieSecure);
        cookie.setPath("/");
        cookie.setMaxAge((int) (expirationMs / 1000L));
        response.addCookie(cookie);
        return token;
    }

    public Map<String, Object> toSafeUserMap(User user) {
        String normalizedRole = AuthUserPrincipal.normalizeRole(user.getRole());
        String first = user.getFirstName() != null ? user.getFirstName().trim() : "";
        String last = user.getLastName() != null ? user.getLastName().trim() : "";
        String fullName = (first + " " + last).trim();
        if (fullName.isBlank()) {
            fullName = user.getEmail() != null ? user.getEmail().split("@")[0] : "Traveler";
        }
        String avatar = user.getAvatarUrl();

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", user.getId());
        map.put("username", fullName);
        map.put("name", fullName);
        map.put("fullName", fullName);
        map.put("full_name", fullName);
        map.put("first_name", first.isBlank() ? fullName : first);
        map.put("last_name", last);
        map.put("firstName", first.isBlank() ? fullName : first);
        map.put("lastName", last);
        map.put("email", user.getEmail());
        map.put("phone", user.getPhone());
        map.put("country", user.getCountry());
        map.put("avatar_url", avatar);
        map.put("avatarUrl", avatar);
        map.put("profile_image", avatar);
        map.put("role", normalizedRole.toLowerCase());
        map.put("normalizedRole", normalizedRole);
        map.put("isAdmin", "ADMIN".equals(normalizedRole));
        map.put("isManager", "HOTEL_MANAGER".equals(normalizedRole) || "ADMIN".equals(normalizedRole));
        map.put("is_verified", user.getIsVerified());
        map.put("is_two_factor_enabled", user.getIsTwoFactorEnabled());
        map.put("is_active", user.getIsActive());
        return map;
    }

    private Map<String, Object> authSuccessPayload(User user, String token, String message) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("success", true);
        map.put("message", message);
        map.put("token", token);
        map.put("user", toSafeUserMap(user));
        map.put("data", toSafeUserMap(user));
        return map;
    }

    private User requireUser(AuthUserPrincipal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return userRepository.findByIdAndDeletedAtIsNull(principal.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
    }

    private String str(Object obj) {
        return obj == null ? "" : String.valueOf(obj).trim();
    }

    private String str(Object obj, String fallback) {
        String val = str(obj);
        return val.isBlank() ? fallback : val;
    }
}
