package com.aureliatravel.backend.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

/**
 * Per-IP rate limits (Bucket4j) for authentication, booking, search, smart-plan and public forms.
 *
 * <p>NS-17:
 * <ul>
 *   <li>The client IP is no longer the first X-Forwarded-For entry, which the client writes.
 *       Each trusted proxy appends the address it saw, so with {@code TRUSTED_PROXY_HOPS=n} the
 *       n-th entry from the right is the real client. With 0 the socket address is used.</li>
 *   <li>Buckets live in size-bounded caches that drop idle IPs, so spoofed or rotating
 *       addresses cannot grow memory without limit.</li>
 *   <li>Smart-plan (calls the ML service) and the public contact/support/feedback forms are limited.</li>
 * </ul>
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    static final int MAX_TRACKED_CLIENTS = 100_000;

    record Rule(String name, Predicate<HttpServletRequest> applies, long capacity, Duration window,
                String message, Cache<String, Bucket> buckets) {
        Rule(String name, Predicate<HttpServletRequest> applies, long capacity, Duration window, String message) {
            this(name, applies, capacity, window, message, Caffeine.newBuilder()
                    .maximumSize(MAX_TRACKED_CLIENTS)
                    .expireAfterAccess(window.plusMinutes(1))
                    .build());
        }

        Bucket bucketFor(String clientIp) {
            return buckets.get(clientIp, k -> Bucket.builder()
                    .addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, window).build())
                    .build());
        }
    }

    private final int trustedProxyHops;
    private final List<Rule> rules;

    public RateLimitFilter(@Value("${aurelia.rate-limit.trusted-proxy-hops:1}") int trustedProxyHops) {
        this.trustedProxyHops = Math.max(0, trustedProxyHops);
        this.rules = List.of(
                // The session check (GET /me) runs on every page load and guesses nothing; counting it
                // let ordinary browsing use up the budget and block logins for a whole network.
                new Rule("auth", r -> path(r).startsWith("/api/auth/") && !path(r).equals("/api/auth/me"),
                        40, Duration.ofMinutes(1), "Too many authentication requests. Please retry shortly."),
                // NS-13: booking creation holds inventory, so it gets a much tighter budget than search.
                new Rule("booking", r -> isPost(r) && path(r).startsWith("/api/bookings"),
                        20, Duration.ofHours(1), "Too many booking attempts. Please try again later."),
                // Each plan request calls the ML service and the weather API.
                new Rule("smart-plan", r -> isPost(r) && path(r).startsWith("/api/smart-plan"),
                        20, Duration.ofMinutes(1), "Too many trip plans requested. Please wait a moment."),
                // So does each trip change preview.
                new Rule("trip-proposals", r -> isPost(r) && path(r).matches("/api/trips/\\d+/proposals/?"),
                        20, Duration.ofMinutes(1), "Too many trip changes requested. Please wait a moment."),
                new Rule("trip-assistant", r -> isPost(r) && path(r).startsWith("/api/assistant"),
                        10, Duration.ofMinutes(1), "Too many messages. Please wait a moment."),
                new Rule("public-forms", r -> isPost(r) && (path(r).equals("/api/support/contact")
                        || path(r).equals("/api/platform/contact") || path(r).equals("/api/trips/feedback")),
                        10, Duration.ofHours(1), "Too many submissions. Please try again later."),
                new Rule("search", r -> "GET".equalsIgnoreCase(r.getMethod())
                        && (path(r).startsWith("/api/hotels") || path(r).startsWith("/api/smart-plan")),
                        120, Duration.ofMinutes(1), "Search rate limit exceeded. Please wait a moment.")
        );
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String clientIp = resolveClientIp(request);
        for (Rule rule : rules) {
            if (rule.applies().test(request)) {
                if (!rule.bucketFor(clientIp).tryConsume(1)) {
                    writeTooManyRequests(response, rule.message());
                    return;
                }
                break;
            }
        }
        filterChain.doFilter(request, response);
    }

    /** The address appended by the outermost trusted proxy, or the socket address. */
    String resolveClientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (trustedProxyHops == 0) {
            return remote;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return remote;
        }
        String[] hops = forwarded.split(",");
        int index = hops.length - trustedProxyHops;
        if (index < 0) {
            // Fewer entries than proxies we trust: the leftmost was still written by a proxy.
            index = 0;
        }
        String candidate = hops[index].trim();
        return candidate.isEmpty() || candidate.length() > 64 ? remote : candidate;
    }

    List<Rule> rules() {
        return rules;
    }

    private static String path(HttpServletRequest request) {
        return request.getRequestURI();
    }

    private static boolean isPost(HttpServletRequest request) {
        return "POST".equalsIgnoreCase(request.getMethod());
    }

    private void writeTooManyRequests(HttpServletResponse response, String msg) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType("application/json");
        response.getWriter().write("{\"success\":false,\"message\":\"" + msg + "\"}");
    }
}
