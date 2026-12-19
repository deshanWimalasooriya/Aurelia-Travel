package com.aureliatravel.backend.service;

import com.aureliatravel.backend.entity.User;
import com.aureliatravel.backend.repository.UserRepository;
import com.aureliatravel.backend.security.AttemptLimiter;
import com.aureliatravel.backend.security.AuthUserPrincipal;
import com.aureliatravel.backend.security.JwtService;
import com.aureliatravel.backend.security.SessionCookies;
import com.aureliatravel.backend.security.TotpService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Regression tests for NS-03 (role on sign-up), NS-09 (2FA and reset-code brute force),
 * NS-10 (logout/reset revoke sessions), NS-11 (Google sign-in), NS-25/26.
 */
class AuthServiceSecurityTest {

    private static final String SECRET = "test-only-secret-0123456789-abcdefghijklmnop";
    private static final String TOTP_SECRET = "JBSWY3DPEHPK3PXP";

    private UserRepository userRepository;
    private TotpService totpService;
    private JwtService jwtService;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        totpService = mock(TotpService.class);
        jwtService = new JwtService(SECRET, 3_600_000L);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            if (u.getId() == null) u.setId(100L);
            return u;
        });
    }

    private AuthService service(String googleClientId) {
        return new AuthService(userRepository, encoder, jwtService, totpService, new AttemptLimiter(),
                mock(RestClient.class), googleClientId, "token", new SessionCookies(false, "Lax"));
    }

    private AuthService service() {
        return service("");
    }

    private User existingUser(long id, String email, String password, boolean twoFactor) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setFirstName("Test");
        u.setLastName("User");
        u.setRole("USER");
        u.setIsActive(true);
        u.setPasswordHash(password == null ? null : encoder.encode(password));
        u.setIsTwoFactorEnabled(twoFactor);
        u.setTwoFactorSecret(twoFactor ? TOTP_SECRET : null);
        when(userRepository.findByEmailAndDeletedAtIsNull(email)).thenReturn(Optional.of(u));
        when(userRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(u));
        return u;
    }

    private static int status(ResponseStatusException ex) {
        return ex.getStatusCode().value();
    }

    private static Map<String, Object> body(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    // ---------------------------------------------------------------- NS-03 / NS-26

    @Test
    void registerIgnoresClientSuppliedRole() {
        when(userRepository.existsByEmailAndDeletedAtIsNull(anyString())).thenReturn(false);
        service().register(body("email", "new@example.com", "password", "longenough1", "role", "HOTEL_MANAGER"),
                new MockHttpServletResponse());
        verify(userRepository).save(argThat(u -> "USER".equals(u.getRole())));
    }

    @Test
    void registerRejectsShortPasswordAndBadEmail() {
        AuthService s = service();
        var shortPw = assertThrows(ResponseStatusException.class,
                () -> s.register(body("email", "a@example.com", "password", "1234567"), new MockHttpServletResponse()));
        assertEquals(400, status(shortPw));
        var badEmail = assertThrows(ResponseStatusException.class,
                () -> s.register(body("email", "not-an-email", "password", "longenough1"), new MockHttpServletResponse()));
        assertEquals(400, status(badEmail));
    }

    // ---------------------------------------------------------------- NS-09: login with 2FA

    @Test
    void passwordStepWith2faReturnsTicketButNoSession() {
        existingUser(7, "twofa@example.com", "correct-horse", true);
        MockHttpServletResponse res = new MockHttpServletResponse();

        Map<String, Object> out = service().login(body("email", "twofa@example.com", "password", "correct-horse"), res);

        assertEquals(true, out.get("requires2FA"));
        assertNotNull(out.get("twoFactorToken"));
        assertFalse(out.containsKey("token"), "no session token before the second factor");
        assertFalse(out.containsKey("userId"), "the user id is not needed and not returned");
        assertNull(res.getCookie("token"));
    }

    @Test
    void secondStepWithoutTicketIsRejectedEvenWithCorrectCode() {
        existingUser(7, "twofa@example.com", "correct-horse", true);
        when(totpService.matchStep(TOTP_SECRET, "123456")).thenReturn(1000L);

        var ex = assertThrows(ResponseStatusException.class,
                () -> service().verifyLogin2fa(null, "123456", new MockHttpServletResponse()));
        assertEquals(401, status(ex));
    }

    @Test
    void secondStepRejectsAccessTokenUsedAsTicket() {
        existingUser(7, "twofa@example.com", "correct-horse", true);
        when(totpService.matchStep(TOTP_SECRET, "123456")).thenReturn(1000L);
        String access = jwtService.generateToken(7L, "twofa@example.com", "USER", "", "", 0);

        var ex = assertThrows(ResponseStatusException.class,
                () -> service().verifyLogin2fa(access, "123456", new MockHttpServletResponse()));
        assertEquals(401, status(ex));
    }

    @Test
    void secondStepWithTicketAndCodeIssuesSessionAndRejectsReplay() {
        existingUser(7, "twofa@example.com", "correct-horse", true);
        when(totpService.matchStep(TOTP_SECRET, "123456")).thenReturn(1000L);
        AuthService s = service();
        String ticket = (String) s.login(body("email", "twofa@example.com", "password", "correct-horse"),
                new MockHttpServletResponse()).get("twoFactorToken");

        MockHttpServletResponse res = new MockHttpServletResponse();
        Map<String, Object> out = s.verifyLogin2fa(ticket, "123456", res);
        assertEquals(true, out.get("success"));
        assertNotNull(res.getCookie("token"));

        var replay = assertThrows(ResponseStatusException.class,
                () -> s.verifyLogin2fa(ticket, "123456", new MockHttpServletResponse()));
        assertEquals(401, status(replay), "the same code must not work twice");
    }

    @Test
    void fiveWrongCodesLockTheAccountEvenForTheRightCode() {
        existingUser(7, "twofa@example.com", "correct-horse", true);
        when(totpService.matchStep(eq(TOTP_SECRET), anyString())).thenReturn(-1L);
        when(totpService.matchStep(TOTP_SECRET, "123456")).thenReturn(1000L);
        AuthService s = service();
        String ticket = jwtService.generateTwoFactorToken(7L, 0);

        for (int i = 0; i < AttemptLimiter.MAX_FAILURES; i++) {
            assertThrows(ResponseStatusException.class,
                    () -> s.verifyLogin2fa(ticket, "000000", new MockHttpServletResponse()));
        }
        var locked = assertThrows(ResponseStatusException.class,
                () -> s.verifyLogin2fa(ticket, "123456", new MockHttpServletResponse()));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS.value(), status(locked));
    }

    @Test
    void ticketIsReadFromBodyOrCookie() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        assertEquals("b", AuthService.resolveTwoFactorToken(body("twoFactorToken", "b"), req));
        req.setCookies(new Cookie(AuthService.TWO_FACTOR_COOKIE, "c"));
        assertEquals("c", AuthService.resolveTwoFactorToken(body(), req));
    }

    @Test
    void suspendedUserCannotLogInEvenWithCorrectPassword() {
        User u = existingUser(7, "s@example.com", "correct-horse", false);
        u.setIsActive(false);
        var ex = assertThrows(ResponseStatusException.class,
                () -> service().login(body("email", "s@example.com", "password", "correct-horse"), new MockHttpServletResponse()));
        assertEquals(403, status(ex));
    }

    @Test
    void wrongPasswordDoesNotRevealSuspension() {
        User u = existingUser(7, "s@example.com", "correct-horse", false);
        u.setIsActive(false);
        var ex = assertThrows(ResponseStatusException.class,
                () -> service().login(body("email", "s@example.com", "password", "wrong"), new MockHttpServletResponse()));
        assertEquals(401, status(ex));
    }

    // ---------------------------------------------------------------- NS-25

    @Test
    void cannotRegenerateSecretWhile2faIsEnabled() {
        existingUser(7, "twofa@example.com", "correct-horse", true);
        AuthUserPrincipal p = new AuthUserPrincipal(7L, "twofa@example.com", "USER", "", "");
        var ex = assertThrows(ResponseStatusException.class, () -> service().generate2fa(p));
        assertEquals(409, status(ex));
    }

    @Test
    void disabling2faNeedsPasswordAndCode() {
        User u = existingUser(7, "twofa@example.com", "correct-horse", true);
        when(totpService.matchStep(TOTP_SECRET, "123456")).thenReturn(1000L);
        AuthUserPrincipal p = new AuthUserPrincipal(7L, "twofa@example.com", "USER", "", "");
        AuthService s = service();

        assertThrows(ResponseStatusException.class, () -> s.disable2fa(p, "wrong", "123456"));
        assertTrue(u.getIsTwoFactorEnabled());

        s.disable2fa(p, "correct-horse", "123456");
        assertFalse(u.getIsTwoFactorEnabled());
        assertNull(u.getTwoFactorSecret());
    }

    // ---------------------------------------------------------------- NS-10

    @Test
    void logoutRevokesAllSessions() {
        User u = existingUser(7, "a@example.com", "correct-horse", false);
        service().logout(new AuthUserPrincipal(7L, "a@example.com", "USER", "", ""), new MockHttpServletResponse());
        assertEquals(1, u.getTokenVersion());
    }

    // ---------------------------------------------------------------- NS-09: reset codes

    @Test
    void fiveWrongResetCodesDestroyThePendingCode() {
        User u = existingUser(7, "r@example.com", "correct-horse", false);
        u.setResetOtp("654321");
        u.setResetOtpExpiry(Instant.now().plusSeconds(600));
        AuthService s = service();

        for (int i = 0; i < AttemptLimiter.MAX_FAILURES; i++) {
            assertThrows(ResponseStatusException.class, () -> s.verifyResetCode("r@example.com", "000000"));
        }
        assertNull(u.getResetOtp(), "after 5 failures the code is wiped and must be requested again");
        assertThrows(ResponseStatusException.class, () -> s.verifyResetCode("r@example.com", "654321"));
    }

    @Test
    void passwordResetRevokesSessionsAndAppliesPolicy() {
        User u = existingUser(7, "r@example.com", "correct-horse", false);
        u.setResetOtp("654321");
        u.setResetOtpExpiry(Instant.now().plusSeconds(600));
        AuthService s = service();

        assertThrows(ResponseStatusException.class, () -> s.resetPassword("r@example.com", "654321", "short"));
        s.resetPassword("r@example.com", "654321", "a-new-long-password");

        assertEquals(1, u.getTokenVersion());
        assertTrue(encoder.matches("a-new-long-password", u.getPasswordHash()));
        assertNull(u.getResetOtp());
    }

    // ---------------------------------------------------------------- NS-11: Google

    private Map<String, Object> googleInfo(String aud, String emailVerified) {
        return new HashMap<>(Map.of(
                "aud", aud, "iss", "https://accounts.google.com", "email", "g@example.com",
                "email_verified", emailVerified, "sub", "google-sub-1"));
    }

    @Test
    void googleSignInFailsClosedWithoutClientId() {
        AuthService s = spy(service(""));
        doReturn(googleInfo("any-app", "true")).when(s).fetchGoogleTokenInfo(anyString());
        var ex = assertThrows(ResponseStatusException.class,
                () -> s.googleLogin(body("credential", "x"), new MockHttpServletResponse()));
        assertEquals(503, status(ex));
    }

    @Test
    void googleSignInRejectsOtherAudienceAndUnverifiedEmail() {
        AuthService s = spy(service("our-client-id"));
        doReturn(googleInfo("someone-elses-app", "true")).when(s).fetchGoogleTokenInfo(anyString());
        assertEquals(401, status(assertThrows(ResponseStatusException.class,
                () -> s.googleLogin(body("credential", "x"), new MockHttpServletResponse()))));

        doReturn(googleInfo("our-client-id", "false")).when(s).fetchGoogleTokenInfo(anyString());
        assertEquals(401, status(assertThrows(ResponseStatusException.class,
                () -> s.googleLogin(body("credential", "x"), new MockHttpServletResponse()))));
    }

    @Test
    void googleSignInRespectsSuspensionAnd2fa() {
        User u = existingUser(7, "g@example.com", "correct-horse", true);
        AuthService s = spy(service("our-client-id"));
        doReturn(googleInfo("our-client-id", "true")).when(s).fetchGoogleTokenInfo(anyString());

        Map<String, Object> out = s.googleLogin(body("credential", "x"), new MockHttpServletResponse());
        assertEquals(true, out.get("requires2FA"), "Google sign-in must not skip 2FA");
        assertFalse(out.containsKey("token"));

        u.setIsActive(false);
        assertEquals(403, status(assertThrows(ResponseStatusException.class,
                () -> s.googleLogin(body("credential", "x"), new MockHttpServletResponse()))));
    }

    @Test
    void passwordChangeNeedsTheCurrentPasswordAndRevokesOtherSessions() {
        User user = new User();
        user.setId(5L);
        user.setEmail("p@example.com");
        user.setFirstName("P");
        user.setLastName("Q");
        user.setRole("USER");
        user.setPasswordHash(encoder.encode("current-password"));
        when(userRepository.findByIdAndDeletedAtIsNull(5L)).thenReturn(Optional.of(user));
        AuthUserPrincipal principal = new AuthUserPrincipal(5L, "p@example.com", "USER", "P", "Q");
        AuthService auth = service("");
        var response = new org.springframework.mock.web.MockHttpServletResponse();

        assertThrows(ResponseStatusException.class,
                () -> auth.changePassword(principal, "wrong", "a-new-password", response));
        assertTrue(encoder.matches("current-password", user.getPasswordHash()));
        assertThrows(ResponseStatusException.class,
                () -> auth.changePassword(null, "current-password", "a-new-password", response));

        assertEquals(true, auth.changePassword(principal, "current-password", "a-new-password", response).get("success"));
        assertTrue(encoder.matches("a-new-password", user.getPasswordHash()));
        assertEquals(1, user.getTokenVersion());
        assertNotNull(response.getHeader("Set-Cookie"), "this browser stays signed in");
    }
}
