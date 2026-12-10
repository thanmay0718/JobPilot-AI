package com.placementpilot.backend.discovery.health;

import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CrawlStatus;
import com.placementpilot.backend.company.entity.SourceHealthStatus;
import com.placementpilot.backend.job.entity.JobSource;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Tracks operational health transitions for CompanySource and JobSource records.
 * Failed source checks never expire or mutate canonical job listings.
 */
@Service
public class SourceHealthService {

    private static final int FAILING_THRESHOLD = 3;

    public void recordCompanySourceSuccess(
            CompanySource source,
            Integer httpStatus,
            long durationMs,
            Instant checkedAt
    ) {
        source.setConsecutiveFailureCount(0);
        source.setLastCheckedAt(checkedAt);
        source.setLastSuccessAt(checkedAt);
        source.setLastCrawledAt(checkedAt);
        source.setLastCrawlStatus(CrawlStatus.SUCCESS);
        source.setLastHttpStatus(httpStatus);
        source.setLastErrorCategory(null);
        source.setLastResponseDurationMs(durationMs);
        source.setHealthStatus(source.isActive() ? SourceHealthStatus.HEALTHY : SourceHealthStatus.DISABLED);
    }

    public void recordCompanySourceFailure(
            CompanySource source,
            Integer httpStatus,
            String errorCategory,
            long durationMs,
            Instant checkedAt
    ) {
        int nextConsecutive = source.getConsecutiveFailureCount() + 1;
        source.setFailureCount(source.getFailureCount() + 1);
        source.setConsecutiveFailureCount(nextConsecutive);
        source.setLastCheckedAt(checkedAt);
        source.setLastFailureAt(checkedAt);
        source.setLastCrawledAt(checkedAt);
        source.setLastCrawlStatus(httpStatus != null && httpStatus == 429 ? CrawlStatus.RATE_LIMITED : CrawlStatus.FAILED);
        source.setLastHttpStatus(httpStatus);
        source.setLastErrorCategory(truncate(errorCategory, 60));
        source.setLastResponseDurationMs(durationMs);
        if (source.isActive()) {
            source.setHealthStatus(nextConsecutive >= FAILING_THRESHOLD
                    ? SourceHealthStatus.FAILING
                    : SourceHealthStatus.DEGRADED);
        } else {
            source.setHealthStatus(SourceHealthStatus.DISABLED);
        }
    }

    public void recordJobSourceSuccess(
            JobSource source,
            Integer httpStatus,
            long durationMs,
            Instant attemptedAt
    ) {
        source.setConsecutiveFailureCount(0);
        source.setLastAttemptedAt(attemptedAt);
        source.setLastSuccessAt(attemptedAt);
        source.setLastHttpStatus(httpStatus);
        source.setLastError(null);
        source.setLastResponseDurationMs(durationMs);
        source.setHealthStatus(source.isActive() ? SourceHealthStatus.HEALTHY : SourceHealthStatus.DISABLED);
    }

    public void recordJobSourceFailure(
            JobSource source,
            Integer httpStatus,
            String sanitizedError,
            long durationMs,
            Instant attemptedAt
    ) {
        int nextConsecutive = source.getConsecutiveFailureCount() + 1;
        source.setFailureCount(source.getFailureCount() + 1);
        source.setConsecutiveFailureCount(nextConsecutive);
        source.setLastAttemptedAt(attemptedAt);
        source.setLastFailureAt(attemptedAt);
        source.setLastHttpStatus(httpStatus);
        source.setLastError(truncate(sanitizedError, 500));
        source.setLastResponseDurationMs(durationMs);
        if (source.isActive()) {
            source.setHealthStatus(nextConsecutive >= FAILING_THRESHOLD
                    ? SourceHealthStatus.FAILING
                    : SourceHealthStatus.DEGRADED);
        } else {
            source.setHealthStatus(SourceHealthStatus.DISABLED);
        }
    }

    public boolean isEligibleForScheduling(JobSource source, Instant now) {
        if (!source.isActive() || source.getHealthStatus() == SourceHealthStatus.DISABLED) {
            return false;
        }
        if (source.getConsecutiveFailureCount() == 0 || source.getLastFailureAt() == null) {
            return true;
        }
        long multiplier = 1L << Math.min(source.getConsecutiveFailureCount() - 1, 5);
        Instant nextRetryAt = source.getLastFailureAt().plusSeconds((long) source.getBackoffSeconds() * multiplier);
        return !now.isBefore(nextRetryAt);
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }
}
