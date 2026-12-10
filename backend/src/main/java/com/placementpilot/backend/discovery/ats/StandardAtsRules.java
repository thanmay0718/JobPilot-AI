package com.placementpilot.backend.discovery.ats;

import com.placementpilot.backend.company.entity.AtsPlatform;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Built-in extensible ATS provider detection rules for supported platforms.
 */
@Component
public class StandardAtsRules {

    private StandardAtsRules() {
    }

    static Optional<AtsDetectionRule.RuleMatch> matchHostAndBody(
            AtsPlatform provider,
            AtsDetectionRule.DetectionContext ctx,
            List<String> hostSuffixes,
            Pattern tenantPattern,
            String bodyMarker,
            String signalLabel
    ) {
        String host = ctx.finalUri() != null && ctx.finalUri().getHost() != null
                ? ctx.finalUri().getHost().toLowerCase(Locale.ROOT)
                : "";
        String urlToInspect = ctx.finalUrl() != null ? ctx.finalUrl() : ctx.initialUrl();
        String body = ctx.bodySnippet() != null ? ctx.bodySnippet().toLowerCase(Locale.ROOT) : "";

        int score = 0;
        List<AtsDetectionEvidence> evidence = new ArrayList<>();
        String tenant = null;

        boolean hostMatched = hostSuffixes.stream().anyMatch(suffix -> host.equals(suffix) || host.endsWith("." + suffix));
        if (hostMatched) {
            score += 55;
            evidence.add(new AtsDetectionEvidence("ATS_DOMAIN", "Matched official " + signalLabel + " domain: " + host, 55));
        }

        if (tenantPattern != null && urlToInspect != null) {
            Matcher matcher = tenantPattern.matcher(urlToInspect);
            if (matcher.find()) {
                tenant = matcher.group(1);
                if (hostMatched) {
                    score += 30;
                    evidence.add(new AtsDetectionEvidence("ATS_BOARD_PATH", "Extracted board/tenant identifier: " + tenant, 30));
                }
            }
        }

        if (bodyMarker != null && !bodyMarker.isBlank() && body.contains(bodyMarker.toLowerCase(Locale.ROOT))) {
            int weight = hostMatched ? 15 : 35;
            score += weight;
            evidence.add(new AtsDetectionEvidence("BODY_REFERENCE", "Observed " + signalLabel + " reference in page payload", weight));
        }

        if (score == 0) {
            return Optional.empty();
        }
        return Optional.of(new AtsDetectionRule.RuleMatch(provider, tenant, Math.min(score, 100), evidence));
    }

    @Component
    public static class GreenhouseRule implements AtsDetectionRule {
        private static final Pattern TENANT = Pattern.compile("greenhouse\\.io/(?:v1/boards/)?([a-zA-Z0-9_-]+)", Pattern.CASE_INSENSITIVE);
        @Override public AtsPlatform provider() { return AtsPlatform.GREENHOUSE; }
        @Override public Optional<RuleMatch> evaluate(DetectionContext ctx) {
            return matchHostAndBody(provider(), ctx, List.of("boards.greenhouse.io", "job-boards.greenhouse.io", "boards-api.greenhouse.io"), TENANT, "boards.greenhouse.io", "Greenhouse");
        }
    }

    @Component
    public static class LeverRule implements AtsDetectionRule {
        private static final Pattern TENANT = Pattern.compile("lever\\.co/(?:v0/postings/)?([a-zA-Z0-9_-]+)", Pattern.CASE_INSENSITIVE);
        @Override public AtsPlatform provider() { return AtsPlatform.LEVER; }
        @Override public Optional<RuleMatch> evaluate(DetectionContext ctx) {
            return matchHostAndBody(provider(), ctx, List.of("jobs.lever.co", "api.lever.co"), TENANT, "jobs.lever.co", "Lever");
        }
    }

    @Component
    public static class AshbyRule implements AtsDetectionRule {
        private static final Pattern TENANT = Pattern.compile("ashbyhq\\.com/(?:posting-api/job-board/)?([a-zA-Z0-9_.-]+)", Pattern.CASE_INSENSITIVE);
        @Override public AtsPlatform provider() { return AtsPlatform.ASHBY; }
        @Override public Optional<RuleMatch> evaluate(DetectionContext ctx) {
            return matchHostAndBody(provider(), ctx, List.of("jobs.ashbyhq.com", "api.ashbyhq.com"), TENANT, "jobs.ashbyhq.com", "Ashby");
        }
    }

    @Component
    public static class WorkdayRule implements AtsDetectionRule {
        private static final Pattern TENANT = Pattern.compile("https?://([^.]+)\\.(?:wd\\d+\\.)?myworkdayjobs\\.com", Pattern.CASE_INSENSITIVE);
        @Override public AtsPlatform provider() { return AtsPlatform.WORKDAY; }
        @Override public Optional<RuleMatch> evaluate(DetectionContext ctx) {
            return matchHostAndBody(provider(), ctx, List.of("myworkdayjobs.com"), TENANT, "myworkdayjobs.com", "Workday");
        }
    }

    @Component
    public static class SmartRecruitersRule implements AtsDetectionRule {
        private static final Pattern TENANT = Pattern.compile("smartrecruiters\\.com/(?:v1/companies/)?([a-zA-Z0-9_-]+)", Pattern.CASE_INSENSITIVE);
        @Override public AtsPlatform provider() { return AtsPlatform.SMARTRECRUITERS; }
        @Override public Optional<RuleMatch> evaluate(DetectionContext ctx) {
            return matchHostAndBody(provider(), ctx, List.of("jobs.smartrecruiters.com", "api.smartrecruiters.com"), TENANT, "smartrecruiters.com", "SmartRecruiters");
        }
    }

    @Component
    public static class IcimsRule implements AtsDetectionRule {
        private static final Pattern TENANT = Pattern.compile("https?://([^.]+)\\.icims\\.com", Pattern.CASE_INSENSITIVE);
        @Override public AtsPlatform provider() { return AtsPlatform.ICIMS; }
        @Override public Optional<RuleMatch> evaluate(DetectionContext ctx) {
            return matchHostAndBody(provider(), ctx, List.of("icims.com"), TENANT, "icims.com", "iCIMS");
        }
    }

    @Component
    public static class WorkableRule implements AtsDetectionRule {
        private static final Pattern TENANT = Pattern.compile("apply\\.workable\\.com/([a-zA-Z0-9_-]+)", Pattern.CASE_INSENSITIVE);
        @Override public AtsPlatform provider() { return AtsPlatform.WORKABLE; }
        @Override public Optional<RuleMatch> evaluate(DetectionContext ctx) {
            return matchHostAndBody(provider(), ctx, List.of("apply.workable.com"), TENANT, "apply.workable.com", "Workable");
        }
    }

    @Component
    public static class TaleoRule implements AtsDetectionRule {
        private static final Pattern TENANT = Pattern.compile("https?://([^.]+)\\.taleo\\.net", Pattern.CASE_INSENSITIVE);
        @Override public AtsPlatform provider() { return AtsPlatform.TALEO; }
        @Override public Optional<RuleMatch> evaluate(DetectionContext ctx) {
            return matchHostAndBody(provider(), ctx, List.of("taleo.net"), TENANT, "taleo.net", "Taleo");
        }
    }
}
