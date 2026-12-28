package com.placementpilot.backend.analytics.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Validated, timezone-aware analytics filter parameters with DST-safe UTC conversion.
 */
public record CareerAnalyticsFilter(
        String range,
        LocalDate fromDate,
        LocalDate toDate,
        ZoneId zone,
        Instant periodStart,
        Instant periodEndExclusive,
        LocalDate previousFromDate,
        LocalDate previousToDate,
        Instant previousStart,
        Instant previousEndExclusive,
        boolean comparisonAvailable,
        String company,
        String role,
        String location,
        String employmentType,
        String workMode,
        UUID resumeId
) {
    public static final Set<String> VALID_RANGES = Set.of(
            "7d", "30d", "90d", "6m", "this_year", "all_time", "custom"
    );
    public static final int MAX_CUSTOM_DAYS = 1826; // ~5 years

    public static CareerAnalyticsFilter resolve(
            String rangeParam,
            LocalDate fromParam,
            LocalDate toParam,
            ZoneId zone,
            String company,
            String role,
            String location,
            String employmentType,
            String workMode,
            UUID resumeId,
            LocalDate todayInZone
    ) {
        String normalizedRange = (rangeParam == null || rangeParam.isBlank())
                ? "30d"
                : rangeParam.trim().toLowerCase(Locale.ROOT);

        if (!VALID_RANGES.contains(normalizedRange)) {
            throw new BusinessValidationException(
                    "Invalid analytics range '" + rangeParam + "'. Supported values: 7d, 30d, 90d, 6m, this_year, all_time, custom.");
        }

        LocalDate resolvedFrom;
        LocalDate resolvedTo;
        boolean comparisonAvailable = true;

        switch (normalizedRange) {
            case "7d" -> {
                resolvedTo = todayInZone;
                resolvedFrom = todayInZone.minusDays(6);
            }
            case "30d" -> {
                resolvedTo = todayInZone;
                resolvedFrom = todayInZone.minusDays(29);
            }
            case "90d" -> {
                resolvedTo = todayInZone;
                resolvedFrom = todayInZone.minusDays(89);
            }
            case "6m" -> {
                resolvedTo = todayInZone;
                resolvedFrom = todayInZone.minusMonths(6).plusDays(1);
            }
            case "this_year" -> {
                resolvedTo = todayInZone;
                resolvedFrom = LocalDate.of(todayInZone.getYear(), 1, 1);
            }
            case "all_time" -> {
                resolvedFrom = null;
                resolvedTo = todayInZone;
                comparisonAvailable = false;
            }
            case "custom" -> {
                if (fromParam == null || toParam == null) {
                    throw new BusinessValidationException("Custom range requires both 'from' and 'to' dates (YYYY-MM-DD).");
                }
                if (fromParam.isAfter(toParam)) {
                    throw new BusinessValidationException("'from' date must not be after 'to' date.");
                }
                long span = ChronoUnit.DAYS.between(fromParam, toParam) + 1;
                if (span > MAX_CUSTOM_DAYS) {
                    throw new BusinessValidationException("Custom date range cannot exceed " + MAX_CUSTOM_DAYS + " days.");
                }
                resolvedFrom = fromParam;
                resolvedTo = toParam;
            }
            default -> throw new BusinessValidationException("Unsupported range: " + normalizedRange);
        }

        Instant periodStart = resolvedFrom != null ? resolvedFrom.atStartOfDay(zone).toInstant() : null;
        Instant periodEndExclusive = resolvedTo.plusDays(1).atStartOfDay(zone).toInstant();

        LocalDate prevFrom = null;
        LocalDate prevTo = null;
        Instant prevStart = null;
        Instant prevEndExclusive = null;

        if (comparisonAvailable && resolvedFrom != null) {
            long days = ChronoUnit.DAYS.between(resolvedFrom, resolvedTo) + 1;
            prevTo = resolvedFrom.minusDays(1);
            prevFrom = prevTo.minusDays(days - 1);
            prevStart = prevFrom.atStartOfDay(zone).toInstant();
            prevEndExclusive = prevTo.plusDays(1).atStartOfDay(zone).toInstant();
        }

        return new CareerAnalyticsFilter(
                normalizedRange,
                resolvedFrom,
                resolvedTo,
                zone,
                periodStart,
                periodEndExclusive,
                prevFrom,
                prevTo,
                prevStart,
                prevEndExclusive,
                comparisonAvailable,
                clean(company),
                clean(role),
                clean(location),
                cleanUpper(employmentType),
                cleanUpper(workMode),
                resumeId
        );
    }

    public boolean inCurrentPeriod(Instant instant) {
        if (instant == null) {
            return false;
        }
        if (periodStart != null && instant.isBefore(periodStart)) {
            return false;
        }
        return instant.isBefore(periodEndExclusive);
    }

    public boolean inPreviousPeriod(Instant instant) {
        if (!comparisonAvailable || instant == null || previousStart == null || previousEndExclusive == null) {
            return false;
        }
        return !instant.isBefore(previousStart) && instant.isBefore(previousEndExclusive);
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String cleanUpper(String value) {
        String c = clean(value);
        return c == null ? null : c.toUpperCase(Locale.ROOT);
    }
}
