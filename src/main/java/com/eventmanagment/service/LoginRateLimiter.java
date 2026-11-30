package com.eventmanagment.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe per-client sliding-window rate limiter protecting authentication
 * endpoints from brute-force attempts. Expired client buckets are removed
 * periodically so abandoned keys do not accumulate indefinitely.
 */
@Component
public class LoginRateLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final long CLEANUP_EVERY_REQUESTS = 128;

    private final int maxAttemptsPerMinute;
    private final ConcurrentHashMap<String, Deque<Instant>> attemptsByClient = new ConcurrentHashMap<>();
    private final AtomicLong requestCounter = new AtomicLong();

    public LoginRateLimiter(
            @Value("${app.security.login-rate-limit-per-minute:30}") int maxAttemptsPerMinute) {
        this.maxAttemptsPerMinute = Math.max(1, maxAttemptsPerMinute);
    }

    public boolean allowRequest(String clientKey) {
        String key = (clientKey == null || clientKey.isBlank()) ? "unknown" : clientKey.trim();
        Instant now = Instant.now();
        Instant windowStart = now.minus(WINDOW);
        AtomicBoolean allowed = new AtomicBoolean(false);

        attemptsByClient.compute(key, (ignored, timestamps) -> {
            Deque<Instant> window = timestamps == null ? new ArrayDeque<>() : timestamps;
            discardExpired(window, windowStart);

            if (window.size() < maxAttemptsPerMinute) {
                window.addLast(now);
                allowed.set(true);
            }
            return window.isEmpty() ? null : window;
        });

        if (requestCounter.incrementAndGet() % CLEANUP_EVERY_REQUESTS == 0) {
            cleanupExpiredBuckets(now.minus(WINDOW));
        }
        return allowed.get();
    }

    public void reset(String clientKey) {
        if (clientKey != null) {
            attemptsByClient.remove(clientKey.trim());
        }
    }

    private void cleanupExpiredBuckets(Instant windowStart) {
        attemptsByClient.forEach((key, ignored) -> attemptsByClient.computeIfPresent(key, (currentKey, window) -> {
            discardExpired(window, windowStart);
            return window.isEmpty() ? null : window;
        }));
    }

    private void discardExpired(Deque<Instant> window, Instant windowStart) {
        while (!window.isEmpty() && window.peekFirst().isBefore(windowStart)) {
            window.removeFirst();
        }
    }
}
