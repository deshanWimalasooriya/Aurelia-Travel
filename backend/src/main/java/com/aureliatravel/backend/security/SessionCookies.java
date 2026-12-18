package com.aureliatravel.backend.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Locale;

/**
 * Writes the HTTP-only auth cookies with one consistent Secure / SameSite policy (NS-18).
 *
 * <p>SameSite comes from {@code aurelia.jwt.cookie-same-site} (env {@code COOKIE_SAME_SITE}):
 * <ul>
 *   <li>{@code Lax} (default): right when the frontend and API share a site, e.g.
 *       app.example.com and api.example.com, or locally on localhost.</li>
 *   <li>{@code None}: needed when they are on different sites (Firebase *.web.app frontend
 *       calling an API on another domain). Browsers only accept it with Secure, so startup
 *       fails if {@code COOKIE_SECURE} is false. Safari and Firefox's strict mode may still
 *       block such third-party cookies; the API on a subdomain of the frontend's domain avoids that.</li>
 *   <li>{@code Strict}: same site only, and the cookie is not sent when arriving from a link.</li>
 * </ul>
 */
@Component
public class SessionCookies {

    private final boolean secure;
    private final String sameSite;

    public SessionCookies(
            @Value("${aurelia.jwt.cookie-secure:false}") boolean secure,
            @Value("${aurelia.jwt.cookie-same-site:Lax}") String sameSite
    ) {
        this.secure = secure;
        this.sameSite = normalise(sameSite);
        if ("None".equals(this.sameSite) && !secure) {
            throw new IllegalStateException(
                    "COOKIE_SAME_SITE=None requires COOKIE_SECURE=true; browsers reject SameSite=None cookies without Secure.");
        }
    }

    static String normalise(String raw) {
        String value = raw == null || raw.isBlank() ? "lax" : raw.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "lax" -> "Lax";
            case "strict" -> "Strict";
            case "none" -> "None";
            default -> throw new IllegalStateException(
                    "COOKIE_SAME_SITE must be Lax, Strict or None, not '" + raw + "'");
        };
    }

    public void set(HttpServletResponse response, String name, String value, String path, Duration maxAge) {
        response.addHeader(HttpHeaders.SET_COOKIE, build(name, value, path, maxAge).toString());
    }

    public void clear(HttpServletResponse response, String name, String path) {
        response.addHeader(HttpHeaders.SET_COOKIE, build(name, "", path, Duration.ZERO).toString());
    }

    private ResponseCookie build(String name, String value, String path, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite(sameSite)
                .path(path)
                .maxAge(maxAge)
                .build();
    }

    public boolean isSecure() {
        return secure;
    }

    public String getSameSite() {
        return sameSite;
    }
}
