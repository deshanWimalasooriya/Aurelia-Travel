package com.aureliatravel.backend.security;

import com.aureliatravel.backend.service.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** NS-18: cookie attributes and the CSRF header guard for cookie-authenticated writes. */
class CookieAndCsrfSecurityTest {

    // ---------------------------------------------------------------- SessionCookies

    @Test
    void cookieCarriesHttpOnlySecureAndSameSite() {
        MockHttpServletResponse res = new MockHttpServletResponse();
        new SessionCookies(true, "none").set(res, "token", "abc", "/", Duration.ofHours(1));
        String header = res.getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(header);
        assertTrue(header.contains("token=abc"));
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("Secure"));
        assertTrue(header.contains("SameSite=None"));
        assertTrue(header.contains("Max-Age=3600"));
    }

    @Test
    void defaultIsLaxAndClearExpiresTheCookie() {
        SessionCookies cookies = new SessionCookies(false, null);
        assertEquals("Lax", cookies.getSameSite());
        MockHttpServletResponse res = new MockHttpServletResponse();
        cookies.clear(res, "token", "/");
        String header = res.getHeader(HttpHeaders.SET_COOKIE);
        assertTrue(header.contains("Max-Age=0"));
        assertTrue(header.contains("SameSite=Lax"));
        assertFalse(header.contains("Secure"));
    }

    @Test
    void sameSiteNoneWithoutSecureFailsAtStartup() {
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> new SessionCookies(false, "None"));
        assertTrue(ex.getMessage().contains("COOKIE_SECURE"));
    }

    @Test
    void unknownSameSiteValueIsRejected() {
        assertThrows(IllegalStateException.class, () -> new SessionCookies(true, "sometimes"));
        assertEquals("Strict", new SessionCookies(false, " STRICT ").getSameSite());
    }

    // ---------------------------------------------------------------- CsrfHeaderFilter

    private final CsrfHeaderFilter filter = new CsrfHeaderFilter("token");

    private MockHttpServletResponse run(MockHttpServletRequest req, FilterChain chain) throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, chain);
        return res;
    }

    @Test
    void cookieAuthenticatedWriteWithoutHeaderIsBlocked() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/bookings");
        req.setCookies(new Cookie("token", "session-jwt"));
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletResponse res = run(req, chain);

        assertEquals(403, res.getStatus());
        verifyNoInteractions(chain);
    }

    @Test
    void twoFactorCookieIsAlsoGuarded() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/verify-2fa-login");
        req.setCookies(new Cookie(AuthService.TWO_FACTOR_COOKIE, "ticket"));
        FilterChain chain = mock(FilterChain.class);

        assertEquals(403, run(req, chain).getStatus());
        verifyNoInteractions(chain);
    }

    @Test
    void cookieAuthenticatedWriteWithHeaderPasses() throws Exception {
        for (String method : new String[]{"POST", "PUT", "PATCH", "DELETE"}) {
            MockHttpServletRequest req = new MockHttpServletRequest(method, "/api/users/1");
            req.setCookies(new Cookie("token", "session-jwt"));
            req.addHeader(CsrfHeaderFilter.HEADER, "XMLHttpRequest");
            FilterChain chain = mock(FilterChain.class);

            run(req, chain);

            verify(chain).doFilter(any(), any());
        }
    }

    @Test
    void readsBearerRequestsAndCookieLessRequestsAreNotChecked() throws Exception {
        MockHttpServletRequest get = new MockHttpServletRequest("GET", "/api/bookings/my-bookings");
        get.setCookies(new Cookie("token", "session-jwt"));
        MockHttpServletRequest bearer = new MockHttpServletRequest("DELETE", "/api/bookings/5");
        bearer.setCookies(new Cookie("token", "session-jwt"));
        bearer.addHeader(HttpHeaders.AUTHORIZATION, "Bearer abc");
        MockHttpServletRequest anonymous = new MockHttpServletRequest("POST", "/api/auth/login");
        MockHttpServletRequest otherCookie = new MockHttpServletRequest("POST", "/api/auth/login");
        otherCookie.setCookies(new Cookie("theme", "dark"));

        for (MockHttpServletRequest req : new MockHttpServletRequest[]{get, bearer, anonymous, otherCookie}) {
            FilterChain chain = mock(FilterChain.class);
            run(req, chain);
            verify(chain).doFilter(any(), any());
        }
    }
}
