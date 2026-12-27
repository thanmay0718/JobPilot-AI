package com.placementpilot.backend.notification.service;

import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchDetailsPayload;
import com.placementpilot.backend.matching.dto.MatchDtos.SkillComparisonDto;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPayload;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Deterministic notification content builder using persisted job and match explanation data.
 * Never calls external AI services and never includes resume content or sensitive PII.
 */
@Component
public class NotificationContentBuilder {

    public BuiltNotification build(
            JobMatch match,
            Job job,
            List<JobLocation> locations,
            MatchExplanation explanation,
            MatchDetailsPayload details
    ) {
        String companyName = job.getCompany() != null && job.getCompany().getName() != null
                ? job.getCompany().getName().trim() : "Company";
        String jobTitle = job.getTitle() != null ? job.getTitle().trim() : "Role";
        String locationSummary = formatLocations(locations);
        String workMode = job.getWorkMode() != null ? job.getWorkMode().name() : "UNSPECIFIED";
        String experienceReq = formatExperience(job);
        String verifiedUrl = sanitizeUrl(job.getCanonicalUrl());
        Instant publishedAt = job.getPostedAt() != null ? job.getPostedAt() : job.getFirstSeenAt();

        SkillComparisonDto skills = details != null && details.skills() != null
                ? details.skills()
                : new SkillComparisonDto(List.of(), List.of(), List.of(), List.of());

        List<String> matchedSkills = new ArrayList<>();
        if (skills.matchedRequired() != null) {
            matchedSkills.addAll(skills.matchedRequired());
        }
        if (skills.matchedPreferred() != null) {
            matchedSkills.addAll(skills.matchedPreferred());
        }
        List<String> missingRequired = skills.missingRequired() != null ? skills.missingRequired() : List.of();
        List<String> missingPreferred = skills.missingPreferred() != null ? skills.missingPreferred() : List.of();

        String rawTitle = String.format("Strong match (%.0f%%): %s at %s",
                match.getMatchScore() != null ? match.getMatchScore().doubleValue() : 0.0,
                jobTitle,
                companyName);
        String title = truncate(rawTitle, 200);

        StringBuilder body = new StringBuilder();
        body.append(jobTitle).append(" at ").append(companyName);
        if (!locationSummary.isBlank()) {
            body.append(" (").append(locationSummary).append(")");
        }
        body.append(" — ").append(workMode).append(".\n");
        body.append("Match score: ").append(match.getMatchScore()).append("% (")
                .append(match.getConfidenceLevel()).append(" confidence).");
        if (!experienceReq.isBlank()) {
            body.append(" Experience: ").append(experienceReq).append(".");
        }
        if (!matchedSkills.isEmpty()) {
            body.append("\nMatched skills: ").append(String.join(", ", matchedSkills)).append(".");
        }
        if (!missingRequired.isEmpty()) {
            body.append("\nMissing required skills: ").append(String.join(", ", missingRequired)).append(".");
        }
        if (explanation != null && explanation.getSummary() != null && !explanation.getSummary().isBlank()) {
            body.append("\n").append(explanation.getSummary().trim());
        }
        if (verifiedUrl != null) {
            body.append("\nApply: ").append(verifiedUrl);
        }

        NotificationPayload payload = new NotificationPayload(
                companyName,
                jobTitle,
                locationSummary,
                workMode,
                experienceReq,
                match.getMatchScore(),
                match.getConfidenceLevel(),
                List.copyOf(matchedSkills),
                List.copyOf(missingRequired),
                List.copyOf(missingPreferred),
                verifiedUrl,
                publishedAt
        );

        return new BuiltNotification(title, body.toString(), payload);
    }

    private static String formatLocations(List<JobLocation> locations) {
        if (locations == null || locations.isEmpty()) {
            return "Unspecified";
        }
        return locations.stream()
                .map(loc -> {
                    if (loc.isRemote() && (loc.getCity() == null || loc.getCity().isBlank())) {
                        return "Remote";
                    }
                    if (loc.getCity() != null && !loc.getCity().isBlank()) {
                        return loc.isRemote() ? loc.getCity() + " (Remote)" : loc.getCity();
                    }
                    return loc.getRawLocationText() != null ? loc.getRawLocationText() : "Unspecified";
                })
                .distinct()
                .limit(3)
                .collect(Collectors.joining(", "));
    }

    private static String formatExperience(Job job) {
        if (job.getExperienceMinYears() == null && job.getExperienceMaxYears() == null) {
            return "Not specified";
        }
        if (job.getExperienceMinYears() != null && job.getExperienceMaxYears() != null) {
            return job.getExperienceMinYears().stripTrailingZeros().toPlainString()
                    + "-" + job.getExperienceMaxYears().stripTrailingZeros().toPlainString() + " yrs";
        }
        if (job.getExperienceMinYears() != null) {
            return job.getExperienceMinYears().stripTrailingZeros().toPlainString() + "+ yrs";
        }
        return "Up to " + job.getExperienceMaxYears().stripTrailingZeros().toPlainString() + " yrs";
    }

    private static String sanitizeUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String trimmed = url.trim();
        if (trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            return trimmed;
        }
        return null;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen - 3) + "...";
    }

    public record BuiltNotification(
            String title,
            String body,
            NotificationPayload payload
    ) {
    }
}
