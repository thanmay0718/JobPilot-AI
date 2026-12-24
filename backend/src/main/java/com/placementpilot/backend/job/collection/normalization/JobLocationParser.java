package com.placementpilot.backend.job.collection.normalization;

import com.placementpilot.backend.company.entity.Company;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic parser turning provider location text into structured location rows.
 * Rules:
 * - The original provider text is always preserved as {@code rawText}.
 * - Country is detected from an explicit country name in the text; otherwise a curated
 *   set of major Indian cities maps to IN; otherwise the registry country of the company
 *   is inherited (documented fallback — the raw text is never lost).
 * - Text containing the word "remote" yields a remote row (no city is guessed from it).
 * - India is never assumed merely because the company operates in India; the company
 *   fallback exists because the schema requires a non-null country code.
 */
public final class JobLocationParser {

    private static final Map<String, String> COUNTRY_NAMES_TO_CODES = Map.ofEntries(
            Map.entry("india", "IN"),
            Map.entry("united states", "US"), Map.entry("usa", "US"), Map.entry("us", "US"),
            Map.entry("united states of america", "US"), Map.entry("america", "US"),
            Map.entry("canada", "CA"),
            Map.entry("united kingdom", "GB"), Map.entry("uk", "GB"), Map.entry("england", "GB"),
            Map.entry("germany", "DE"), Map.entry("france", "FR"), Map.entry("spain", "ES"),
            Map.entry("portugal", "PT"), Map.entry("poland", "PL"), Map.entry("netherlands", "NL"),
            Map.entry("ireland", "IE"), Map.entry("sweden", "SE"), Map.entry("switzerland", "CH"),
            Map.entry("singapore", "SG"), Map.entry("australia", "AU"), Map.entry("new zealand", "NZ"),
            Map.entry("japan", "JP"), Map.entry("israel", "IL"), Map.entry("brazil", "BR"),
            Map.entry("mexico", "MX"), Map.entry("united arab emirates", "AE"), Map.entry("uae", "AE"),
            Map.entry("dubai", "AE"), Map.entry("philippines", "PH"), Map.entry("indonesia", "ID"),
            Map.entry("vietnam", "VN"), Map.entry("malaysia", "MY"), Map.entry("thailand", "TH"));

    private static final Set<String> KNOWN_INDIAN_CITIES = Set.of(
            "bangalore", "bengaluru", "mumbai", "pune", "hyderabad", "chennai", "delhi", "new delhi",
            "noida", "gurgaon", "gurugram", "kolkata", "ahmedabad", "jaipur", "chandigarh", "kochi",
            "coimbatore", "indore", "nagpur", "thiruvananthapuram", "trivandrum", "visakhapatnam",
            "lucknow", "bhopal", "surat", "vadodara", "mangalore", "mangaluru", "mysore", "mysuru",
            "goa", "mohali", "dehradun", "kerala", "remote india");

    private JobLocationParser() {
    }

    public static NormalizedLocation parse(String rawText, Company company) {
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty()) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("remote")) {
            return new NormalizedLocation(null, null, fallbackCountry(text, company), true, text);
        }

        String[] segments = text.split(",");
        String city = segments[0].trim();
        String state = null;
        String countryCode = fallbackCountry(text, company);

        if (segments.length >= 2) {
            String last = segments[segments.length - 1].trim();
            String lastCode = COUNTRY_NAMES_TO_CODES.get(last.toLowerCase(Locale.ROOT));
            if (lastCode != null) {
                countryCode = lastCode;
                if (segments.length >= 3) {
                    String middle = segments[segments.length - 2].trim();
                    if (COUNTRY_NAMES_TO_CODES.get(middle.toLowerCase(Locale.ROOT)) == null) {
                        state = middle;
                    }
                }
            } else if (segments.length == 2) {
                // "Pune, Maharashtra" style — second segment treated as state.
                state = last;
            }
        }
        if (city.isEmpty()) {
            city = null;
        } else {
            city = LocationNormalizer.canonicalCity(city);
        }
        if (city != null && KNOWN_INDIAN_CITIES.contains(city.toLowerCase(Locale.ROOT))) {
            countryCode = "IN";
        }
        return new NormalizedLocation(city, state, countryCode, false, text);
    }

    public static String fallbackCountry(String text, Company company) {
        String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : COUNTRY_NAMES_TO_CODES.entrySet()) {
            String name = entry.getKey();
            if (lower.contains(name) && name.length() > 2) {
                return entry.getValue();
            }
        }
        return company != null && company.getCountryCode() != null ? company.getCountryCode() : "IN";
    }
}
