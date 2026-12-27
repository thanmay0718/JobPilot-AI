package com.placementpilot.backend.matching.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Configuration properties for the automatic job matching engine and quality policy.
 * Disabled by default until explicitly enabled via {@code app.matching.auto.enabled=true}.
 */
@Component
@ConfigurationProperties(prefix = "app.matching.auto")
public class AutoMatchingProperties {

    private boolean enabled = false;
    private long pollIntervalMs = 300_000L;
    private long initialDelayMs = 60_000L;
    private int batchSize = 25;
    private int maxEvaluationsPerRun = 50;
    private int maxRetries = 3;
    private long retryBaseDelaySeconds = 60L;
    private int processingTimeoutMinutes = 10;
    private int defaultMinMatchScore = 75;
    private String defaultMinConfidence = "MEDIUM";
    private BigDecimal defaultMinDataCompleteness = new BigDecimal("70.00");
    private String algorithmVersion = "v1.0.0-deterministic";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public long getPollIntervalMs() {
        return pollIntervalMs;
    }

    public void setPollIntervalMs(long pollIntervalMs) {
        this.pollIntervalMs = pollIntervalMs;
    }

    public long getInitialDelayMs() {
        return initialDelayMs;
    }

    public void setInitialDelayMs(long initialDelayMs) {
        this.initialDelayMs = initialDelayMs;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public int getMaxEvaluationsPerRun() {
        return maxEvaluationsPerRun;
    }

    public void setMaxEvaluationsPerRun(int maxEvaluationsPerRun) {
        this.maxEvaluationsPerRun = maxEvaluationsPerRun;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public void setMaxRetries(int maxRetries) {
        this.maxRetries = maxRetries;
    }

    public long getRetryBaseDelaySeconds() {
        return retryBaseDelaySeconds;
    }

    public void setRetryBaseDelaySeconds(long retryBaseDelaySeconds) {
        this.retryBaseDelaySeconds = retryBaseDelaySeconds;
    }

    public int getProcessingTimeoutMinutes() {
        return processingTimeoutMinutes;
    }

    public void setProcessingTimeoutMinutes(int processingTimeoutMinutes) {
        this.processingTimeoutMinutes = processingTimeoutMinutes;
    }

    public int getDefaultMinMatchScore() {
        return defaultMinMatchScore;
    }

    public void setDefaultMinMatchScore(int defaultMinMatchScore) {
        this.defaultMinMatchScore = defaultMinMatchScore;
    }

    public String getDefaultMinConfidence() {
        return defaultMinConfidence;
    }

    public void setDefaultMinConfidence(String defaultMinConfidence) {
        this.defaultMinConfidence = defaultMinConfidence;
    }

    public BigDecimal getDefaultMinDataCompleteness() {
        return defaultMinDataCompleteness;
    }

    public void setDefaultMinDataCompleteness(BigDecimal defaultMinDataCompleteness) {
        this.defaultMinDataCompleteness = defaultMinDataCompleteness;
    }

    public String getAlgorithmVersion() {
        return algorithmVersion;
    }

    public void setAlgorithmVersion(String algorithmVersion) {
        this.algorithmVersion = algorithmVersion;
    }
}
