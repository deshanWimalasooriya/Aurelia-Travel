package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.security.AttemptLimiter;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.ImageUrlPolicy;
import com.aureliatravel.backend.security.JwtService;
import com.aureliatravel.backend.security.SessionCookies;
import com.aureliatravel.backend.security.TotpService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Handles registration, login, Google sign-in, TOTP 2FA, session cookies, and password resets.
 *
 * <p>Security rules (see the NS-xx findings):
 * <ul>
 *   <li>Self-registration always creates a USER; the client cannot pick a role (NS-03).</li>
 *   <li>With 2FA enabled, a correct password yields only a 5-minute 2FA ticket; the session is issued
 *       after the code is checked against that ticket (NS-09).</li>
 *   <li>Short codes (2FA, reset) are limited per account and compared in constant time (NS-09).</li>
 *   <li>Logout and password reset bump token_version, revoking every existing session (NS-10).</li>
 *   <li>Google sign-in fails closed without a client ID and needs a verified email (NS-11).</li>
 * </ul>
 */
@Service
public class AuthService {

    public static final String TWO_FACTOR_COOKIE = "aurelia_2fa";
    static final int MIN_PASSWORD_LENGTH = 8;
    /** BCrypt only uses the first 72 bytes; Spring Security rejects longer input. */
    static final int MAX_PASSWORD_BYTES = 72;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Set<String> GOOGLE_ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");
    private static final String INVALID_2FA = "Invalid 2FA code";
    private static final String TOO_MANY_ATTEMPTS = "Too many attempts. Please wait 15 minutes and try again.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TotpService totpService;
    private final AttemptLimiter attemptLimiter;
    private final RestClient restClient;
    private final String googleClientId;
    private final String cookieName;
    private final SessionCookies sessionCookies;
    private final SecureRandom random = new SecureRandom();
    /** Last accepted TOTP time step per user, so one code cannot be used twice (replay). */
    private final Map<Long, Long> lastTotpStep = new ConcurrentHashMap<>();
    /** Compared against when the email is unknown, so response time doesn't reveal registered emails. */
    private final String dummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            TotpService totpService,
            AttemptLimiter attemptLimiter,
            @Qualifier("genericRestClient") RestClient restClient,
            @Value("${aurelia.google.client-id:}") String googleClientId,
            @Value("${aurelia.jwt.cookie-name:token}") String cookieName,
            SessionCookies sessionCookies
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.totpService = totpService;
        this.attemptLimiter = attemptLimiter;
        this.restClient = restClient;
        this.googleClientId = googleClientId;
        this.cookieName = cookieName;
        this.sessionCookies = sessionCookies;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    // ------------------------------------------------------------------ registration & login

    @Transactional
    public Map<String, Object> register(Map<String, Object> req, HttpServletResponse response) {
        String email = str(req.get("email")).toLowerCase();
        String password = str(req.get("password"));
        String username = str(req.get("username"));
        String firstName = str(req.get("first_name"), str(req.get("firstName"), !username.isBlank() ? username.split("\\s+")[0] : "Traveler"));
        String lastName = str(req.get("last_name"), str(req.get("lastName"), username.contains(" ") ? username.substring(username.indexOf(' ') + 1) : ""));

        if (email.length() > 255 || !EMAIL.matcher(email).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid email address is required");
        }
        validatePasswordPolicy(password);
        if (userRepository.existsByEmailAndDeletedAtIsNull(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }

        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setFirstName(truncate(firstName, 100));
        user.setLastName(truncate(lastName.isBlank() ? "Guest" : lastName, 100));
        user.setPhone(truncate(str(req.get("phone")), 50));
        user.setCountry(truncate(str(req.get("country"), "Sri Lanka"), 100));
        // NS-03: never trust a client-supplied role. Becoming a hotel manager is a separate flow.
        user.setRole("USER");
        // NS-16 (open): stays auto-verified until an email provider is configured to deliver links.
        user.setIsVerified(true);
        user.setVerificationToken(UUID.randomUUID().toString());
        user = userRepository.save(user);

        String token = issueCookieAndToken(user, response);
        return authSuccessPayload(user, token, "Account registered successfully");
    }

    public Map<String, Object> login(Map<String, Object> req, HttpServletResponse response) {
        String email = str(req.get("email")).toLowerCase();
        String password = str(req.get("password"));

        User user = userRepository.findByEmailAndDeletedAtIsNull(email).orElse(null);
        boolean passwordOk = user != null && user.getPasswordHash() != null
                && passwordEncoder.matches(password, user.getPasswordHash());
        if (user == null) {
            passwordEncoder.matches(password, dummyPasswordHash);
        }
        if (!passwordOk) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        // Checked after the password, so the suspended state isn't revealed to someone without it.
        requireActive(user);

        if (Boolean.TRUE.equals(user.getIsTwoFactorEnabled())) {
            return twoFactorChallenge(user, response);
        }

        String token = issueCookieAndToken(user, response);
        return authSuccessPayload(user, token, "Login successful");
    }

    @Transactional
    public Map<String, Object> googleLogin(Map<String, Object> req, HttpServletResponse response) {
        if (googleClientId == null || googleClientId.isBlank()) {
            // NS-11: without an audience to check, any Google token for any app would be accepted.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google sign-in is not configured");
        }
        String credential = str(req.get("credential"), str(req.get("token")));
        if (credential.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Google ID token is required");
        }

        Map<String, Object> tokenInfo;
        try {
            tokenInfo = fetchGoogleTokenInfo(credential);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Failed to verify Google token");
        }
        if (tokenInfo == null || tokenInfo.get("email") == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Google token");
        }
        if (!googleClientId.equals(str(tokenInfo.get("aud")))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google token audience mismatch");
        }
        if (!GOOGLE_ISSUERS.contains(str(tokenInfo.get("iss")))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid Google token issuer");
        }
        if (!"true".equalsIgnoreCase(str(tokenInfo.get("email_verified")))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google account email is not verified");
        }

        String email = str(tokenInfo.get("email")).toLowerCase();
        String firstName = str(tokenInfo.get("given_name"), "Traveler");
        String lastName = str(tokenInfo.get("family_name"), "");
        String picture = str(tokenInfo.get("picture"));
        String sub = str(tokenInfo.get("sub"));

        User user = userRepository.findByEmailAndDeletedAtIsNull(email).orElseGet(() -> {
            User created = new User();
            created.setEmail(email);
            created.setFirstName(truncate(firstName, 100));
            created.setLastName(truncate(lastName.isBlank() ? "User" : lastName, 100));
            created.setAvatarUrl(ImageUrlPolicy.defaults().allowedOrNull(picture));
            created.setGoogleId(sub);
            created.setRole("USER");
            created.setIsVerified(true);
            return userRepository.save(created);
        });

        requireActive(user);

        if (user.getGoogleId() == null && !sub.isBlank()) {
            user.setGoogleId(sub);
            if (user.getAvatarUrl() == null) {
                user.setAvatarUrl(ImageUrlPolicy.defaults().allowedOrNull(picture));
            }
            userRepository.save(user);
        }

        // NS-11: Google sign-in must not bypass the account's second factor.
        if (Boolean.TRUE.equals(user.getIsTwoFactorEnabled())) {
            return twoFactorChallenge(user, response);
        }

        String token = issueCookieAndToken(user, response);
        return authSuccessPayload(user, token, "Google login successful");
    }

    /** Calls Google's tokeninfo endpoint. Separate method so tests can stub the network call. */
    Map<String, Object> fetchGoogleTokenInfo(String credential) {
        return restClient.get()
                .uri("https://oauth2.googleapis.com/tokeninfo?id_token={credential}", credential)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
    }

    @Transactional
    public Map<String, Object> logout(AuthUserPrincipal principal, HttpServletResponse response) {
        if (principal != null) {
            // NS-10: revoke the session on the server, not just in this browser.
            userRepository.findByIdAndDeletedAtIsNull(principal.getId()).ifPresent(user -> {
                user.bumpTokenVersion();
                userRepository.save(user);
            });
        }
        clearCookie(response, cookieName, "/");
        clearCookie(response, TWO_FACTOR_COOKIE, "/api/auth");
        return Map.of("success", true, "message", "Logged out successfully");
    }

    public Map<String, Object> currentUser(AuthUserPrincipal principal) {
        if (principal == null) {
            return unauthenticated();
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
                .orElseGet(this::unauthenticated);
    }

    // ------------------------------------------------------------------ two-factor authentication

    @Transactional
    public Map<String, Object> generate2fa(AuthUserPrincipal principal) {
        User user = requireUser(principal);
        if (Boolean.TRUE.equals(user.getIsTwoFactorEnabled())) {
            // NS-25: silently replacing an active secret would lock the owner out.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Two-factor authentication is already enabled. Disable it first.");
        }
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
        if (Boolean.TRUE.equals(user.getIsTwoFactorEnabled())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Two-factor authentication is already enabled");
        }
        checkTotp(user, code, "2fa-enable:" + user.getId(), HttpStatus.BAD_REQUEST);
        user.setIsTwoFactorEnabled(true);
        userRepository.save(user);
        return Map.of("success", true, "message", "Two-factor authentication enabled");
    }

    @Transactional
    public Map<String, Object> disable2fa(AuthUserPrincipal principal, String password, String code) {
        User user = requireUser(principal);
        if (!Boolean.TRUE.equals(user.getIsTwoFactorEnabled())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Two-factor authentication is not enabled");
        }
        if (user.getPasswordHash() != null && !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Current password is incorrect");
        }
        checkTotp(user, code, "2fa-disable:" + user.getId(), HttpStatus.UNAUTHORIZED);
        user.setIsTwoFactorEnabled(false);
        user.setTwoFactorSecret(null);
        userRepository.save(user);
        return Map.of("success", true, "message", "Two-factor authentication disabled");
    }

    /**
     * Second step of a 2FA login. Requires the ticket issued by a correct password (or Google
     * sign-in) within the last 5 minutes; a user id or email alone is not enough (NS-09).
     */
    public Map<String, Object> verifyLogin2fa(String twoFactorToken, String code, HttpServletResponse response) {
        if (twoFactorToken == null || twoFactorToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Your sign-in session expired. Please sign in again.");
        }
        JwtService.VerifiedToken ticket;
        try {
            ticket = jwtService.verify(twoFactorToken, JwtService.TYPE_TWO_FACTOR);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Your sign-in session expired. Please sign in again.");
        }
        User user = userRepository.findByIdAndDeletedAtIsNull(ticket.userId())
                .filter(u -> u.getTokenVersion() == ticket.tokenVersion())
                .filter(u -> Boolean.TRUE.equals(u.getIsTwoFactorEnabled()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Your sign-in session expired. Please sign in again."));
        requireActive(user);

        checkTotp(user, code, "2fa-login:" + user.getId(), HttpStatus.UNAUTHORIZED);

        clearCookie(response, TWO_FACTOR_COOKIE, "/api/auth");
        String token = issueCookieAndToken(user, response);
        return authSuccessPayload(user, token, "2FA verification successful");
    }

    /** Reads the 2FA ticket from the request body or, failing that, the {@value #TWO_FACTOR_COOKIE} cookie. */
    public static String resolveTwoFactorToken(Map<String, Object> body, HttpServletRequest request) {
        Object fromBody = body != null ? body.get("twoFactorToken") : null;
        if (fromBody != null && !String.valueOf(fromBody).isBlank()) {
            return String.valueOf(fromBody);
        }
        if (request.getCookies() != null) {
            for (Cookie c : request.getCookies()) {
                if (TWO_FACTOR_COOKIE.equals(c.getName())) {
                    return c.getValue();
                }
            }
        }
        return null;
    }

    private Map<String, Object> twoFactorChallenge(User user, HttpServletResponse response) {
        String ticket = jwtService.generateTwoFactorToken(user.getId(), user.getTokenVersion());
        sessionCookies.set(response, TWO_FACTOR_COOKIE, ticket, "/api/auth",
                Duration.ofMillis(JwtService.TWO_FACTOR_TTL_MS));
        // The ticket is also returned in the body because the deployed frontend and API are on
        // different sites, where browsers may not send the cookie back.
        return Map.of(
                "success", true,
                "requires2FA", true,
                "twoFactorToken", ticket,
                "message", "2FA verification required"
        );
    }

    /** Checks a TOTP code with per-account lockout and replay protection; throws on failure. */
    private void checkTotp(User user, String code, String limiterKey, HttpStatus failureStatus) {
        if (attemptLimiter.isBlocked(limiterKey)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_ATTEMPTS);
        }
        long step = totpService.matchStep(user.getTwoFactorSecret(), code == null ? null : code.trim());
        Long lastStep = lastTotpStep.get(user.getId());
        if (step < 0 || (lastStep != null && step <= lastStep)) {
            attemptLimiter.recordFailure(limiterKey);
            throw new ResponseStatusException(failureStatus, INVALID_2FA);
        }
        lastTotpStep.put(user.getId(), step);
        attemptLimiter.reset(limiterKey);
    }

    // ------------------------------------------------------------------ email verification & reset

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
            attemptLimiter.reset(resetKey(user.getEmail()));
            // NS-16 (open): the code is not delivered yet; an email provider must be wired up.
        });
        return Map.of("success", true, "message", "If that email exists, a reset code has been generated");
    }

    @Transactional
    public Map<String, Object> verifyResetCode(String email, String code) {
        checkResetCode(email, code);
        return Map.of("success", true, "message", "Code verified");
    }

    @Transactional
    public Map<String, Object> resetPassword(String email, String code, String newPassword) {
        User user = checkResetCode(email, code);
        validatePasswordPolicy(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setResetOtp(null);
        user.setResetOtpExpiry(null);
        // NS-10: a password reset signs out every existing session.
        user.bumpTokenVersion();
        userRepository.save(user);
        attemptLimiter.reset(resetKey(user.getEmail()));
        return Map.of("success", true, "message", "Password reset successful");
    }

    /**
     * Changes the password of a signed-in user. Needs the current password, so a borrowed or stolen
     * session can't take over the account, and signs out every other session.
     */
    @Transactional
    public Map<String, Object> changePassword(
            AuthUserPrincipal principal, String currentPassword, String newPassword, HttpServletResponse response
    ) {
        User user = requireUser(principal);
        if (user.getPasswordHash() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "This account signs in with Google and has no password to change");
        }
        String key = "password-change:" + user.getId();
        if (attemptLimiter.isBlocked(key)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_ATTEMPTS);
        }
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            attemptLimiter.recordFailure(key);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Current password is incorrect");
        }
        attemptLimiter.reset(key);
        validatePasswordPolicy(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.bumpTokenVersion();
        userRepository.save(user);
        return authSuccessPayload(user, issueCookieAndToken(user, response), "Password changed");
    }

    /**
     * Validates a reset code. Five wrong codes destroy the pending code, so brute force has to
     * start over with a new code each time (NS-09).
     */
    private User checkResetCode(String email, String code) {
        String key = resetKey(email);
        User user = userRepository.findByEmailAndDeletedAtIsNull(email.toLowerCase())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expired or invalid reset code"));
        if (attemptLimiter.isBlocked(key)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, TOO_MANY_ATTEMPTS);
        }
        boolean valid = user.getResetOtp() != null && code != null
                && MessageDigest.isEqual(user.getResetOtp().getBytes(StandardCharsets.UTF_8), code.trim().getBytes(StandardCharsets.UTF_8))
                && user.getResetOtpExpiry() != null && user.getResetOtpExpiry().isAfter(Instant.now());
        if (!valid) {
            if (attemptLimiter.recordFailure(key) && user.getResetOtp() != null) {
                user.setResetOtp(null);
                user.setResetOtpExpiry(null);
                userRepository.save(user);
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expired or invalid reset code");
        }
        return user;
    }

    private static String resetKey(String email) {
        return "reset:" + (email == null ? "" : email.trim().toLowerCase());
    }

    // ------------------------------------------------------------------ helpers

    static void validatePasswordPolicy(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is too long (max 72 bytes)");
        }
    }

    private void requireActive(User user) {
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Account is suspended");
        }
    }

    private String issueCookieAndToken(User user, HttpServletResponse response) {
        String token = jwtService.generateToken(
                user.getId(), user.getEmail(), user.getRole(), user.getFirstName(), user.getLastName(), user.getTokenVersion()
        );
        sessionCookies.set(response, cookieName, token, "/", Duration.ofMillis(jwtService.getExpirationMs()));
        return token;
    }

    private void clearCookie(HttpServletResponse response, String name, String path) {
        sessionCookies.clear(response, name, path);
    }

    private Map<String, Object> unauthenticated() {
        Map<String, Object> unauth = new LinkedHashMap<>();
        unauth.put("success", false);
        unauth.put("authenticated", false);
        unauth.put("data", null);
        return unauth;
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
        map.put("city", user.getCity());
        map.put("address_line_1", user.getAddressLine1());
        map.put("dob", user.getDateOfBirth() == null ? null : user.getDateOfBirth().toString());
        map.put("currency", user.getCurrency());
        map.put("language", user.getLanguage());
        map.put("email_preferences", Map.of(
                "promos", Boolean.TRUE.equals(user.getEmailPromos()),
                "bookings", Boolean.TRUE.equals(user.getEmailBookings())));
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

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private String str(Object obj) {
        return obj == null ? "" : String.valueOf(obj).trim();
    }

    private String str(Object obj, String fallback) {
        String val = str(obj);
        return val.isBlank() ? fallback : val;
    }
}
