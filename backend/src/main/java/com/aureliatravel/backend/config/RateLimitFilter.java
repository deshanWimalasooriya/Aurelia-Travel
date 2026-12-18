package com.aureliatravel.backend.config;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Applies Bucket4j IP rate limiting to authentication and public search endpoints.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final Map<String, Bucket> authBuckets = new ConcurrentHashMap<>();
    private final Map<String, Bucket> searchBuckets = new ConcurrentHashMap<>();
    /** NS-13: booking creation holds inventory, so it gets a much tighter budget than search. */
    private final Map<String, Bucket> bookingBuckets = new ConcurrentHashMap<>();

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String path = request.getRequestURI();
        String clientIp = resolveClientIp(request);

        if (path.startsWith("/api/auth/")) {
            Bucket bucket = authBuckets.computeIfAbsent(clientIp, k -> createBucket(40, Duration.ofMinutes(1)));
            if (!bucket.tryConsume(1)) {
                writeTooManyRequests(response, "Too many authentication requests. Please retry shortly.");
                return;
            }
        } else if ("POST".equalsIgnoreCase(request.getMethod()) && path.startsWith("/api/bookings")) {
            Bucket bucket = bookingBuckets.computeIfAbsent(clientIp, k -> createBucket(20, Duration.ofHours(1)));
            if (!bucket.tryConsume(1)) {
                writeTooManyRequests(response, "Too many booking attempts. Please try again later.");
                return;
            }
        } else if ("GET".equalsIgnoreCase(request.getMethod())
                && (path.startsWith("/api/hotels") || path.startsWith("/api/smart-plan"))) {
            Bucket bucket = searchBuckets.computeIfAbsent(clientIp, k -> createBucket(120, Duration.ofMinutes(1)));
            if (!bucket.tryConsume(1)) {
                writeTooManyRequests(response, "Search rate limit exceeded. Please wait a moment.");
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private Bucket createBucket(long capacity, Duration window) {
        Bandwidth limit = Bandwidth.builder()
                .capacity(capacity)
                .refillGreedy(capacity, window)
                .build();
        return Bucket.builder().addLimit(limit).build();
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private void writeTooManyRequests(HttpServletResponse response, String msg) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType("application/json");
        response.getWriter().write("{\"success\":false,\"message\":\"" + msg + "\"}");
    }
}
