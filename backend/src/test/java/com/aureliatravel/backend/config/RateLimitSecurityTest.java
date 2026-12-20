package com.aureliatravel.backend.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/** NS-17: client IP cannot be spoofed past trusted proxies; limits cover the expensive public endpoints. */
class RateLimitSecurityTest {

    private static MockHttpServletRequest request(String method, String path, String remote, String xff) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, path);
        req.setRemoteAddr(remote);
        if (xff != null) req.addHeader("X-Forwarded-For", xff);
        return req;
    }

    @Test
    void behindOneProxyTheAppendedAddressWinsOverClientSuppliedOnes() {
        RateLimitFilter filter = new RateLimitFilter(1);
        // The client sent "X-Forwarded-For: 1.2.3.4"; the proxy appended the real address.
        assertEquals("203.0.113.9", filter.resolveClientIp(request("GET", "/", "10.0.0.2", "1.2.3.4, 203.0.113.9")));
        assertEquals("203.0.113.9", filter.resolveClientIp(request("GET", "/", "10.0.0.2", "203.0.113.9")));
    }

    @Test
    void withNoTrustedProxyTheHeaderIsIgnored() {
        RateLimitFilter filter = new RateLimitFilter(0);
        assertEquals("198.51.100.7", filter.resolveClientIp(request("GET", "/", "198.51.100.7", "1.2.3.4")));
    }

    @Test
    void twoProxiesUseTheSecondEntryFromTheRight() {
        RateLimitFilter filter = new RateLimitFilter(2);
        assertEquals("203.0.113.9",
                filter.resolveClientIp(request("GET", "/", "10.0.0.3", "6.6.6.6, 203.0.113.9, 10.0.0.2")));
    }

    @Test
    void missingOrOversizedHeaderFallsBackToSocketAddress() {
        RateLimitFilter filter = new RateLimitFilter(1);
        assertEquals("10.0.0.2", filter.resolveClientIp(request("GET", "/", "10.0.0.2", null)));
        assertEquals("10.0.0.2", filter.resolveClientIp(request("GET", "/", "10.0.0.2", "x".repeat(200))));
    }

    @Test
    void tripPreviewsAreLimitedButApplyingIsNot() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(0);
        MockHttpServletResponse res = null;
        for (int i = 0; i < 21; i++) {
            res = new MockHttpServletResponse();
            filter.doFilter(request("POST", "/api/trips/5/proposals", "198.51.100.7", null), res, mock(FilterChain.class));
        }
        assertEquals(429, res.getStatus());
        res = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/trips/5/proposals/9/apply", "198.51.100.7", null), res, mock(FilterChain.class));
        assertNotEquals(429, res.getStatus());
    }

    @Test
    void spoofingTheHeaderDoesNotResetTheLimit() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(1);
        int allowed = 0;
        for (int i = 0; i < 30; i++) {
            MockHttpServletResponse res = new MockHttpServletResponse();
            // A new fake address each time, but the proxy-appended address is the same.
            filter.doFilter(request("POST", "/api/smart-plan/generate", "10.0.0.2", "9.9.9." + i + ", 203.0.113.9"),
                    res, mock(FilterChain.class));
            if (res.getStatus() != 429) allowed++;
        }
        assertEquals(20, allowed);
    }

    @Test
    void publicFormsAreLimited() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(0);
        int blocked = 0;
        for (int i = 0; i < 15; i++) {
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(request("POST", "/api/trips/feedback", "198.51.100.7", null), res, mock(FilterChain.class));
            if (res.getStatus() == 429) blocked++;
        }
        assertEquals(5, blocked);
    }

    @Test
    void sessionChecksDoNotUseUpTheLoginBudget() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(0);
        for (int i = 0; i < 200; i++) {
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(request("GET", "/api/auth/me", "203.0.113.9", null), res, mock(FilterChain.class));
            assertNotEquals(429, res.getStatus());
        }
        int allowed = 0;
        for (int i = 0; i < 60; i++) {
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(request("POST", "/api/auth/login", "203.0.113.9", null), res, mock(FilterChain.class));
            if (res.getStatus() != 429) allowed++;
        }
        assertTrue(allowed >= 40 && allowed < 60, "login attempts are still limited, got " + allowed);
    }

    @Test
    void bucketCachesAreBounded() {
        RateLimitFilter filter = new RateLimitFilter(0);
        filter.rules().forEach(rule -> assertEquals(RateLimitFilter.MAX_TRACKED_CLIENTS,
                rule.buckets().policy().eviction().orElseThrow().getMaximum()));
    }
}
