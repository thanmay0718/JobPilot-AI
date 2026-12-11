package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.company.entity.AtsPlatform;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enforces a minimum interval between outbound requests to the same provider platform,
 * derived from {@code job_sources.rate_limit_per_minute}. A value of 0 (or less) is
 * treated as unlimited. Platform-level pacing applies across all sources of that platform.
 */
@Component
public class ProviderRateLimiter {

    private final Map<AtsPlatform, Object> locks = new ConcurrentHashMap<>();
    private final Map<AtsPlatform, Long> nextAllowedRequestAtMs = new ConcurrentHashMap<>();

    /**
     * Blocks until the configured minimum interval for the platform has elapsed.
     */
    public void acquire(AtsPlatform platform, int requestsPerMinute) throws InterruptedException {
        long minIntervalMs = minimumIntervalMs(requestsPerMinute);
        if (minIntervalMs <= 0) {
            return;
        }
        Object lock = locks.computeIfAbsent(platform, key -> new Object());
        synchronized (lock) {
            long now = System.currentTimeMillis();
            Long nextAllowedAt = nextAllowedRequestAtMs.get(platform);
            if (nextAllowedAt != null && nextAllowedAt > now) {
                Thread.sleep(nextAllowedAt - now);
                now = nextAllowedAt;
            }
            nextAllowedRequestAtMs.put(platform, now + minIntervalMs);
        }
    }

    static long minimumIntervalMs(int requestsPerMinute) {
        if (requestsPerMinute <= 0) {
            return 0;
        }
        return Math.max(1, 60_000L / requestsPerMinute);
    }
}
