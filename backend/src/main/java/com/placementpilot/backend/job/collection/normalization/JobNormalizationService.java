package com.placementpilot.backend.job.collection.normalization;

import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.WorkMode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * Deterministic normalization of raw provider payloads into {@link NormalizedJob}s.
 * All rules are pure functions of the payload (+ registry company fallback for country),
 * so normalization is fully testable and reproducible.
 */
@Service
public class JobNormalizationService {

    private static final Pattern INTERN_WORD_PATTERN = Pattern.compile("\\bintern(ship|s)?\\b");

    /**
     * @throws NormalizationException when required identity fields are missing
     */
    public NormalizedJob normalize(RawJobPayload payload, Company company) {
        if (payload == null) {
            throw new NormalizationException("Raw payload must not be null.");
        }
        String title = collapseWhitespace(payload.title());
        if (title == null || title.isBlank()) {
            throw new NormalizationException("Job title is missing.");
        }
        String canonicalUrl = payload.jobUrl() != null && !payload.jobUrl().isBlank()
                ? payload.jobUrl().trim()
                : null;
        if (canonicalUrl == null) {
            throw new NormalizationException("Job posting URL is missing.");
        }
        String normalizedTitle = title.toLowerCase(Locale.ROOT);
        RoleCategory roleCategory = RoleCategoryClassifier.classify(title);
        JobEmploymentType employmentType = resolveEmploymentType(payload, title);
        WorkMode workMode = resolveWorkMode(payload);
        String description = resolveDescription(payload);
        List<NormalizedLocation> locations = resolveLocations(payload, company);

        return new NormalizedJob(
                title,
                normalizedTitle,
                canonicalUrl,
                payload.applyUrl(),
                description,
                roleCategory,
                workMode,
                employmentType,
                payload.department(),
                payload.publishedAt(),
                locations);
    }

    public record ExperienceRange(BigDecimal min, BigDecimal max) {}

    private static final Pattern YEARS = Pattern.compile(
            "(?i)(?<![\\w.])(\\d{1,2})\\s*(?:[-–—]|to)\\s*(\\d{1,2})\\s*(?:years?|yrs?)\\b");
    private static final Pattern EXPERIENCE = Pattern.compile(
            "(?i)(?:\\bexperience(?: required)?\\s*[:=-]?\\s*$|^\\s*(?:of\\s+)?(?:relevant\\s+|professional\\s+|work\\s+)*experience\\b)");

    public static Optional<ExperienceRange> experienceRange(String description) {
        if (description == null) return Optional.empty();
        String text = description.replaceAll("<[^>]+>", " ").replace("&nbsp;", " ")
                .replace("&ndash;", "-").replace('\u00a0', ' ');
        var matcher = YEARS.matcher(text);
        if (!matcher.find()) return Optional.empty();
        if (!EXPERIENCE.matcher(text.substring(0, matcher.start())).find()
                && !EXPERIENCE.matcher(text.substring(matcher.end())).find()) return Optional.empty();
        var min = new BigDecimal(matcher.group(1));
        var max = new BigDecimal(matcher.group(2));
        if (min.compareTo(max) > 0 || matcher.find()) return Optional.empty();
        return Optional.of(new ExperienceRange(min, max));
    }

    private static String collapseWhitespace(String input) {
        if (input == null) {
            return null;
        }
        return input.replaceAll("\\s+", " ").trim();
    }

    private static JobEmploymentType resolveEmploymentType(RawJobPayload payload, String title) {
        String hint = payload.employmentTypeHint();
        if (hint != null) {
            try {
                return JobEmploymentType.valueOf(hint);
            } catch (IllegalArgumentException ex) {
                // Unrecognized provider token falls through to title heuristics.
            }
        }
        String lower = title.toLowerCase(Locale.ROOT);
        if (INTERN_WORD_PATTERN.matcher(lower).find()) {
            return JobEmploymentType.INTERNSHIP;
        }
        if (lower.contains("graduate engineer trainee") || lower.contains("graduate trainee")) {
            return JobEmploymentType.GET_PROGRAM;
        }
        return JobEmploymentType.UNKNOWN;
    }

    private static WorkMode resolveWorkMode(RawJobPayload payload) {
        String hint = payload.workplaceTypeHint();
        if (hint != null) {
            try {
                return WorkMode.valueOf(hint);
            } catch (IllegalArgumentException ex) {
                // fall through
            }
        }
        if (payload.locationTexts() != null) {
            for (String text : payload.locationTexts()) {
                if (text != null && text.toLowerCase(Locale.ROOT).contains("remote")) {
                    return WorkMode.REMOTE;
                }
            }
        }
        return WorkMode.UNSPECIFIED;
    }

    /**
     * Description resolution: sanitized HTML when the provider exposes it; plain text
     * otherwise. Sanitization removes active content before anything is stored.
     */
    private static String resolveDescription(RawJobPayload payload) {
        if (payload.descriptionHtml() != null && !payload.descriptionHtml().isBlank()) {
            return DescriptionSanitizer.sanitize(payload.descriptionHtml());
        }
        if (payload.descriptionPlain() != null && !payload.descriptionPlain().isBlank()) {
            return payload.descriptionPlain().trim();
        }
        return "";
    }

    private static List<NormalizedLocation> resolveLocations(RawJobPayload payload, Company company) {
        Map<String, NormalizedLocation> byKey = new LinkedHashMap<>();
        String hint = payload.workplaceTypeHint();
        boolean hintRemote = "REMOTE".equals(hint);
        boolean hintHybrid = "HYBRID".equals(hint);
        boolean anyLocation = payload.locationTexts() != null && !payload.locationTexts().isEmpty();

        if (anyLocation) {
            for (String text : payload.locationTexts()) {
                NormalizedLocation location = JobLocationParser.parse(text, company);
                if (location != null) {
                    byKey.putIfAbsent(location.dedupKey(), location);
                }
            }
            // A remote workplace hint with a physical city yields both rows.
            if (hintRemote) {
                NormalizedLocation remoteRow = new NormalizedLocation(null, null,
                        JobLocationParser.fallbackCountry(null, company), true, "Remote");
                byKey.putIfAbsent(remoteRow.dedupKey(), remoteRow);
            }
        } else if (hintRemote) {
            NormalizedLocation remoteRow = new NormalizedLocation(null, null,
                    JobLocationParser.fallbackCountry(null, company), true, "Remote");
            byKey.put(remoteRow.dedupKey(), remoteRow);
        } else if (hintHybrid) {
            NormalizedLocation hybridRow = new NormalizedLocation(null, null,
                    JobLocationParser.fallbackCountry(null, company), false, "Hybrid");
            byKey.put(hybridRow.dedupKey(), hybridRow);
        }
        return List.copyOf(new ArrayList<>(byKey.values()));
    }
}
