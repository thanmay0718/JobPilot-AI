package com.placementpilot.backend.job.collection.normalization;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic normalizer for equivalent city names (primarily Indian tech hubs)
 * used during both job location ingestion and candidate preference filtering.
 */
public final class LocationNormalizer {

    private static final Map<String, String> CITY_SYNONYMS_TO_CANONICAL = Map.ofEntries(
            Map.entry("bangalore", "Bengaluru"),
            Map.entry("bengaluru", "Bengaluru"),
            Map.entry("blr", "Bengaluru"),
            Map.entry("gurgaon", "Gurugram"),
            Map.entry("gurugram", "Gurugram"),
            Map.entry("vizag", "Visakhapatnam"),
            Map.entry("visakhapatnam", "Visakhapatnam"),
            Map.entry("bombay", "Mumbai"),
            Map.entry("mumbai", "Mumbai"),
            Map.entry("trivandrum", "Thiruvananthapuram"),
            Map.entry("thiruvananthapuram", "Thiruvananthapuram"),
            Map.entry("mysore", "Mysuru"),
            Map.entry("mysuru", "Mysuru"),
            Map.entry("mangalore", "Mangaluru"),
            Map.entry("mangaluru", "Mangaluru"),
            Map.entry("calcutta", "Kolkata"),
            Map.entry("kolkata", "Kolkata"),
            Map.entry("madras", "Chennai"),
            Map.entry("chennai", "Chennai"),
            Map.entry("hyderabad", "Hyderabad"),
            Map.entry("hyd", "Hyderabad"),
            Map.entry("pune", "Pune"),
            Map.entry("noida", "Noida"),
            Map.entry("delhi", "Delhi"),
            Map.entry("new delhi", "New Delhi")
    );

    private static final Map<String, Set<String>> QUERY_ALIAS_GROUPS = Map.ofEntries(
            Map.entry("bangalore", Set.of("bangalore", "bengaluru", "blr")),
            Map.entry("bengaluru", Set.of("bangalore", "bengaluru", "blr")),
            Map.entry("blr", Set.of("bangalore", "bengaluru", "blr")),
            Map.entry("gurgaon", Set.of("gurgaon", "gurugram")),
            Map.entry("gurugram", Set.of("gurgaon", "gurugram")),
            Map.entry("vizag", Set.of("vizag", "visakhapatnam")),
            Map.entry("visakhapatnam", Set.of("vizag", "visakhapatnam")),
            Map.entry("bombay", Set.of("bombay", "mumbai")),
            Map.entry("mumbai", Set.of("bombay", "mumbai")),
            Map.entry("trivandrum", Set.of("trivandrum", "thiruvananthapuram")),
            Map.entry("thiruvananthapuram", Set.of("trivandrum", "thiruvananthapuram")),
            Map.entry("mysore", Set.of("mysore", "mysuru")),
            Map.entry("mysuru", Set.of("mysore", "mysuru")),
            Map.entry("mangalore", Set.of("mangalore", "mangaluru")),
            Map.entry("mangaluru", Set.of("mangalore", "mangaluru")),
            Map.entry("calcutta", Set.of("calcutta", "kolkata")),
            Map.entry("kolkata", Set.of("calcutta", "kolkata")),
            Map.entry("madras", Set.of("madras", "chennai")),
            Map.entry("chennai", Set.of("madras", "chennai")),
            Map.entry("hyderabad", Set.of("hyderabad", "hyd")),
            Map.entry("hyd", Set.of("hyderabad", "hyd")),
            Map.entry("delhi", Set.of("delhi", "new delhi")),
            Map.entry("new delhi", Set.of("delhi", "new delhi")),
            Map.entry("ncr", Set.of("ncr", "delhi ncr", "delhi", "new delhi", "noida", "gurugram", "gurgaon")),
            Map.entry("delhi ncr", Set.of("ncr", "delhi ncr", "delhi", "new delhi", "noida", "gurugram", "gurgaon"))
    );

    private LocationNormalizer() {
    }

    /**
     * Maps known equivalent city names to their canonical spelling while preserving
     * unknown city names as trimmed.
     */
    public static String canonicalCity(String city) {
        if (city == null) {
            return null;
        }
        String trimmed = city.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String canonical = CITY_SYNONYMS_TO_CANONICAL.get(trimmed.toLowerCase(Locale.ROOT));
        return canonical != null ? canonical : trimmed;
    }

    /**
     * Returns all lowercase equivalent aliases for a city or location token for search/filtering.
     */
    public static Set<String> aliasesLower(String cityOrLocation) {
        if (cityOrLocation == null || cityOrLocation.isBlank()) {
            return Collections.emptySet();
        }
        String lower = cityOrLocation.trim().toLowerCase(Locale.ROOT);
        Set<String> group = QUERY_ALIAS_GROUPS.get(lower);
        if (group != null) {
            return group;
        }
        Set<String> single = new LinkedHashSet<>();
        single.add(lower);
        String canonical = CITY_SYNONYMS_TO_CANONICAL.get(lower);
        if (canonical != null) {
            single.add(canonical.toLowerCase(Locale.ROOT));
        }
        return Collections.unmodifiableSet(single);
    }
}
