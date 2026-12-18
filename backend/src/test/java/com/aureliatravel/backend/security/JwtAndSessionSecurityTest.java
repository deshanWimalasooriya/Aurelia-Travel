package com.aureliatravel.backend.security;

import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Regression tests for NS-08 (JWT secret), NS-10 (session revocation) and the per-account
 * attempt limiter used by NS-09.
 */
class JwtAndSessionSecurityTest {

    static final String TEST_SECRET = "test-only-secret-0123456789-abcdefghijklmnop";

    private UserRepository userRepository;
    private JwtService jwtService;
    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        jwtService = new JwtService(TEST_SECRET, 3_600_000L);
        filter = new JwtAuthenticationFilter(jwtService, userRepository, "token");
    }

    private User user(long id, String role, boolean active, int version) {
        User u = new User();
        u.setId(id);
        u.setEmail("u" + id + "@example.com");
        u.setFirstName("Test");
        u.setLastName("User");
        u.setRole(role);
        u.setIsActive(active);
        u.setTokenVersion(version);
        when(userRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(u));
        return u;
    }

    // ---------------------------------------------------------------- NS-08

    @Test
    void startupFailsWithoutSecret() {
        assertThrows(IllegalStateException.class, () -> new JwtService("", 1000L));
        assertThrows(IllegalStateException.class, () -> new JwtService(null, 1000L));
    }

    @Test
    void startupFailsWithShortSecretInsteadOfPaddingIt() {
        assertThrows(IllegalStateException.class, () -> new JwtService("short-secret", 1000L));
    }

    @Test
    void startupFailsWithPublishedPlaceholderSecrets() {
        assertThrows(IllegalStateException.class,
                () -> new JwtService("aurelia-travel-super-secret-jwt-key-change-in-production-256bit", 1000L));
        assertThrows(IllegalStateException.class,
                () -> new JwtService("replace-with-secure-256-bit-random-secret-key", 1000L));
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        user(1, "ADMIN", true, 0);
        JwtService attacker = new JwtService("attacker-controlled-secret-0123456789-xyz", 3_600_000L);
        String forged = attacker.generateToken(1L, "x@example.com", "ADMIN", "", "", 0);
        assertTrue(filter.authenticate(forged).isEmpty());
    }

    // ---------------------------------------------------------------- token types

    @Test
    void twoFactorTicketIsNotAcceptedAsSession() {
        user(1, "USER", true, 0);
        String ticket = jwtService.generateTwoFactorToken(1L, 0);
        assertTrue(filter.authenticate(ticket).isEmpty(), "a 2FA ticket must not authenticate API calls");
    }

    // ---------------------------------------------------------------- NS-10

    @Test
    void validSessionAuthenticates() {
        user(1, "USER", true, 3);
        String token = jwtService.generateToken(1L, "u1@example.com", "USER", "Test", "User", 3);
        assertEquals(1L, filter.authenticate(token).orElseThrow().getId());
    }

    @Test
    void suspendedUserTokenStopsWorkingImmediately() {
        user(1, "USER", false, 0);
        String token = jwtService.generateToken(1L, "u1@example.com", "USER", "", "", 0);
        assertTrue(filter.authenticate(token).isEmpty());
    }

    @Test
    void deletedUserTokenStopsWorking() {
        when(userRepository.findByIdAndDeletedAtIsNull(9L)).thenReturn(Optional.empty());
        String token = jwtService.generateToken(9L, "gone@example.com", "USER", "", "", 0);
        assertTrue(filter.authenticate(token).isEmpty());
    }

    @Test
    void revokedTokenVersionIsRejected() {
        user(1, "USER", true, 1); // bumped by logout / password reset
        String old = jwtService.generateToken(1L, "u1@example.com", "USER", "", "", 0);
        assertTrue(filter.authenticate(old).isEmpty());
    }

    @Test
    void roleComesFromDatabaseNotFromToken() {
        // Demoted from ADMIN to USER after the token was issued (same version for this test).
        user(1, "USER", true, 0);
        String token = jwtService.generateToken(1L, "u1@example.com", "ADMIN", "", "", 0);
        AuthUserPrincipal p = filter.authenticate(token).orElseThrow();
        assertEquals("USER", p.getRole());
        assertFalse(p.isAdmin());
    }

    // ---------------------------------------------------------------- AttemptLimiter

    @Test
    void limiterBlocksAfterFiveFailuresAndForgetsAfterWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-18T10:00:00Z"));
        AttemptLimiter limiter = new AttemptLimiter(clock);
        for (int i = 0; i < AttemptLimiter.MAX_FAILURES - 1; i++) {
            assertFalse(limiter.recordFailure("k"));
        }
        assertFalse(limiter.isBlocked("k"));
        assertTrue(limiter.recordFailure("k"));
        assertTrue(limiter.isBlocked("k"));
        assertFalse(limiter.isBlocked("other"), "limits are per key");

        clock.advance(AttemptLimiter.WINDOW.plus(Duration.ofSeconds(1)));
        assertFalse(limiter.isBlocked("k"));
    }

    @Test
    void limiterResetClearsFailures() {
        AttemptLimiter limiter = new AttemptLimiter();
        for (int i = 0; i < AttemptLimiter.MAX_FAILURES; i++) limiter.recordFailure("k");
        limiter.reset("k");
        assertFalse(limiter.isBlocked("k"));
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) { this.now = start; }
        void advance(Duration d) { now = now.plus(d); }
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
