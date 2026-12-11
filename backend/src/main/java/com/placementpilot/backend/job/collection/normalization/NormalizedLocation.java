package com.placementpilot.backend.job.collection.normalization;

/**
 * One normalized geographic observation for a job. The original provider text is always
 * preserved in {@code rawText}.
 */
public record NormalizedLocation(
        String city,
        String state,
        String countryCode,
        boolean remote,
        String rawText) {

    public String dedupKey() {
        return (city == null ? "" : city.toLowerCase()) + "|"
                + (countryCode == null ? "" : countryCode.toUpperCase()) + "|" + remote;
    }
}
