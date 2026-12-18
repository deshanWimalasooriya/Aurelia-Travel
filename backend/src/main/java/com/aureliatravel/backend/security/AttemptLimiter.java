package com.aureliatravel.backend.security;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-account failure counter for short codes (2FA, password reset). Unlike the IP rate limiter
 * it cannot be bypassed by rotating IPs or spoofing X-Forwarded-For (NS-09).
 *
 * <p>In-memory: adequate for the current single backend instance. Move to the database or Redis
 * before running more than one instance.
 */
@Component
public class AttemptLimiter {

    public static final int MAX_FAILURES = 5;
    public static final Duration WINDOW = Duration.ofMinutes(15);
    private static final int PRUNE_THRESHOLD = 10_000;

    private final Map<String, Window> failures = new ConcurrentHashMap<>();
    private final Clock clock;

    public AttemptLimiter() {
        this(Clock.systemUTC());
    }

    AttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    /** True when the key has used up its failures for the current window. */
    public boolean isBlocked(String key) {
        Window w = failures.get(key);
        if (w == null) return false;
        if (w.expired(clock.instant())) {
            failures.remove(key, w);
            return false;
        }
        return w.count >= MAX_FAILURES;
    }

    /** Records a failure and returns true if the key is now blocked. */
    public boolean recordFailure(String key) {
        Instant now = clock.instant();
        if (failures.size() > PRUNE_THRESHOLD) {
            failures.entrySet().removeIf(e -> e.getValue().expired(now));
        }
        Window w = failures.compute(key, (k, existing) ->
                existing == null || existing.expired(now) ? new Window(now, 1) : new Window(existing.start, existing.count + 1));
        return w.count >= MAX_FAILURES;
    }

    public void reset(String key) {
        failures.remove(key);
    }

    private record Window(Instant start, int count) {
        boolean expired(Instant now) {
            return now.isAfter(start.plus(WINDOW));
        }
    }
}
