package com.aureliatravel.backend.security;

import com.aureliatravel.backend.service.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * CSRF guard for cookie-authenticated writes (NS-18).
 *
 * <p>Browsers attach the session cookie to cross-site requests too (always with SameSite=None,
 * and on top-level form posts with Lax). So a state-changing request that is authenticated
 * only by a cookie must also carry {@code X-Requested-With}. A plain HTML form cannot set a
 * custom header, and a cross-site script that tries triggers a CORS preflight, which only the
 * allow-listed frontend origins pass.
 *
 * <p>Requests with an {@code Authorization: Bearer} header, and requests without our cookies,
 * carry no ambient credential, so they are not checked.
 */
@Component
public class CsrfHeaderFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Requested-With";
    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final String sessionCookieName;

    public CsrfHeaderFilter(@Value("${aurelia.jwt.cookie-name:token}") String sessionCookieName) {
        this.sessionCookieName = sessionCookieName;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (requiresHeader(request) && isBlank(request.getHeader(HEADER))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            response.getWriter().write("{\"success\":false,\"message\":\"Missing X-Requested-With header\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    boolean requiresHeader(HttpServletRequest request) {
        if (SAFE_METHODS.contains(request.getMethod().toUpperCase())) {
            return false;
        }
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization != null && authorization.startsWith("Bearer ")) {
            return false;
        }
        return hasAuthCookie(request);
    }

    private boolean hasAuthCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie cookie : cookies) {
            String name = cookie.getName();
            if ((sessionCookieName.equals(name) || AuthService.TWO_FACTOR_COOKIE.equals(name)) && !isBlank(cookie.getValue())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
