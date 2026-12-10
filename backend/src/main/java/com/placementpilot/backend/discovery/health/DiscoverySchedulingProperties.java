package com.placementpilot.backend.discovery.health;

import com.placementpilot.backend.company.entity.AtsPlatform;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/**
 * Configurable discovery scheduling, rate-limit, and per-provider concurrency defaults.
 * Actual periodic polling is deferred to Task 1.7.
 */
@Component
@ConfigurationProperties(prefix = "app.discovery.scheduling")
public class DiscoverySchedulingProperties {

    private int defaultRateLimitPerMinute = 30;
    private int defaultBackoffSeconds = 60;
    private Map<AtsPlatform, Integer> providerConcurrencyLimits = new EnumMap<>(AtsPlatform.class);

    public int getDefaultRateLimitPerMinute() {
        return defaultRateLimitPerMinute;
    }

    public void setDefaultRateLimitPerMinute(int defaultRateLimitPerMinute) {
        this.defaultRateLimitPerMinute = defaultRateLimitPerMinute;
    }

    public int getDefaultBackoffSeconds() {
        return defaultBackoffSeconds;
    }

    public void setDefaultBackoffSeconds(int defaultBackoffSeconds) {
        this.defaultBackoffSeconds = defaultBackoffSeconds;
    }

    public Map<AtsPlatform, Integer> getProviderConcurrencyLimits() {
        return providerConcurrencyLimits;
    }

    public void setProviderConcurrencyLimits(Map<AtsPlatform, Integer> providerConcurrencyLimits) {
        this.providerConcurrencyLimits = providerConcurrencyLimits;
    }

    public int concurrencyLimitFor(AtsPlatform platform) {
        return providerConcurrencyLimits.getOrDefault(platform, 2);
    }
}
