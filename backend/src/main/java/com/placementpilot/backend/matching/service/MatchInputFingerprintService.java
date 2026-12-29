package com.placementpilot.backend.matching.service;

import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchCandidateInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchJobInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchLocationInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScoreRequest;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Computes a deterministic SHA-256 fingerprint for matching inputs so unchanged
 * candidate-job evaluations can be skipped without calling the AI service.
 * Irrelevant collection metadata (e.g., lastSeenAt, collectedAt) is intentionally excluded.
 */
@Service
public class MatchInputFingerprintService {

    public static final String RULES_VERSION = "r2-role-elig-skills";

    public String computeFingerprint(
            UUID userId,
            UUID jobId,
            UUID resumeId,
            UUID resumeParseResultId,
            String resumeParseTimestampOrVersion,
            String algorithmVersion,
            AiMatchScoreRequest request
    ) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("v=2|rules=").append(RULES_VERSION);
        appendField(sb, "user", userId);
        appendField(sb, "job", jobId);
        appendField(sb, "resume", resumeId);
        appendField(sb, "parse", resumeParseResultId);
        appendField(sb, "parseRev", resumeParseTimestampOrVersion);
        appendField(sb, "algo", normalizeToken(algorithmVersion));

        if (request != null && request.candidate() != null) {
            AiMatchCandidateInput c = request.candidate();
            appendList(sb, "c.skills", c.skills());
            appendField(sb, "c.expM", c.totalExperienceMonths());
            appendField(sb, "c.expStat", normalizeToken(c.experienceDurationStatus()));
            appendField(sb, "c.resConf", normalizeToken(c.resumeConfidence()));
            appendField(sb, "c.grad", c.graduationYear());
            appendList(sb, "c.roles", c.preferredRoles());
            appendList(sb, "c.locs", c.preferredLocations());
            appendField(sb, "c.wm", normalizeToken(c.remotePreference()));
            appendField(sb, "c.parsed", c.hasParsedResume());
        }

        if (request != null && request.job() != null) {
            AiMatchJobInput j = request.job();
            appendField(sb, "j.title", normalizeText(j.title()));
            appendField(sb, "j.role", normalizeToken(j.roleCategory()));
            appendList(sb, "j.req", j.requiredSkills());
            appendList(sb, "j.pref", j.preferredSkills());
            appendField(sb, "j.expMin", j.experienceMinYears());
            appendField(sb, "j.expMax", j.experienceMaxYears());
            appendField(sb, "j.gradMin", j.graduationYearMin());
            appendField(sb, "j.gradMax", j.graduationYearMax());
            appendField(sb, "j.wm", normalizeToken(j.workMode()));
            appendLocations(sb, j.locations());
        }

        return sha256Hex(sb.toString());
    }

    private static void appendField(StringBuilder sb, String key, Object value) {
        sb.append('|').append(key).append('=').append(value == null ? "" : value);
    }

    private static void appendList(StringBuilder sb, String key, List<String> values) {
        sb.append('|').append(key).append('=');
        if (values == null || values.isEmpty()) {
            return;
        }
        List<String> normalized = values.stream()
                .filter(v -> v != null && !v.isBlank())
                .map(MatchInputFingerprintService::normalizeText)
                .distinct()
                .sorted()
                .toList();
        sb.append(String.join(",", normalized));
    }

    private static void appendLocations(StringBuilder sb, List<AiMatchLocationInput> locations) {
        sb.append("|j.locs=");
        if (locations == null || locations.isEmpty()) {
            return;
        }
        List<String> keys = locations.stream()
                .map(loc -> normalizeText(loc.city()) + ":" + normalizeText(loc.state())
                        + ":" + normalizeToken(loc.countryCode()) + ":" + loc.remote())
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();
        sb.append(String.join(",", keys));
    }

    private static String normalizeToken(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String normalizeText(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available.", ex);
        }
    }
}
