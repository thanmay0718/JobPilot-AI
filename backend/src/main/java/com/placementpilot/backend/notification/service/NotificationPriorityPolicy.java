package com.placementpilot.backend.notification.service;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Deterministic presentation priority bands for qualified job-match notifications.
 * Never mutates the underlying match score or overrides explicit candidate thresholds.
 */
@Component
public class NotificationPriorityPolicy {

    public static final int EXCEPTIONAL_MIN_SCORE = 90;
    public static final int STRONG_MIN_SCORE = 80;
    public static final int GOOD_MIN_SCORE = 75;

    public enum PriorityBand {
        EXCEPTIONAL("Exceptional Match", 3),
        STRONG("Strong Match", 2),
        GOOD("Good Match", 1),
        BELOW_ALERT_THRESHOLD("Below Alert Threshold", 0);

        private final String label;
        private final int rank;

        PriorityBand(String label, int rank) {
            this.label = label;
            this.rank = rank;
        }

        public String label() {
            return label;
        }

        public int rank() {
            return rank;
        }
    }

    public PriorityBand classify(BigDecimal matchScore, int effectiveAlertThreshold) {
        if (matchScore == null) {
            return PriorityBand.BELOW_ALERT_THRESHOLD;
        }
        if (matchScore.compareTo(BigDecimal.valueOf(effectiveAlertThreshold)) < 0) {
            return PriorityBand.BELOW_ALERT_THRESHOLD;
        }
        if (matchScore.compareTo(BigDecimal.valueOf(EXCEPTIONAL_MIN_SCORE)) >= 0) {
            return PriorityBand.EXCEPTIONAL;
        }
        if (matchScore.compareTo(BigDecimal.valueOf(STRONG_MIN_SCORE)) >= 0) {
            return PriorityBand.STRONG;
        }
        if (matchScore.compareTo(BigDecimal.valueOf(GOOD_MIN_SCORE)) >= 0) {
            return PriorityBand.GOOD;
        }
        // Qualified under a lower explicit candidate threshold (e.g., 60% or 0%)
        return PriorityBand.GOOD;
    }
}
