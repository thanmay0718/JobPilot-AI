package com.placementpilot.backend.matching.service;

import com.placementpilot.backend.job.collection.normalization.RoleClassificationService;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService.RoleClassification;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService.RoleFamily;
import com.placementpilot.backend.job.entity.Job;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * Deterministic eligibility evaluator separating candidate eligibility from raw
 * technical skill overlap. Mandatory failures (e.g., non-engineering role for an
 * engineering candidate, explicit senior/management title, or mandatory >1 yr
 * experience for a fresher) always prevent a job from qualifying.
 */
@Service
public class CandidateEligibilityEvaluator {

    public enum EligibilityStatus {
        ELIGIBLE,
        POTENTIALLY_ELIGIBLE,
        INELIGIBLE,
        INSUFFICIENT_DATA
    }

    public record EligibilityResult(
            EligibilityStatus status,
            String code,
            String explanation
    ) {
    }

    private static final Pattern MANDATORY_EXPERIENCE = Pattern.compile(
            "(?i)\\b(?:minimum|at\\s+least|must\\s+have|required\\s*:?\\s*)\\s*(\\d{1,2})\\s*\\+?\\s*(?:years?|yrs?)(?:\\s+of)?\\s+(?:relevant\\s+|professional\\s+|industry\\s+|work\\s+|hands[- ]on\\s+)*experience\\b"
    );
    private static final Pattern PREFERRED_EXPERIENCE = Pattern.compile(
            "(?i)\\b(?:preferred|nice\\s+to\\s+have|plus|bonus|ideally)\\b[^.]{0,60}\\b(\\d{1,2})\\s*\\+?\\s*(?:years?|yrs?)\\b"
    );
    private static final Pattern FRESHER_FRIENDLY = Pattern.compile(
            "(?i)\\b(?:fresh(?:er|ers|\\s+graduates?)|new\\s+grad(?:uate|uates)?|no\\s+prior\\s+experience|entry[- ]level|graduate\\s+program|0\\s*(?:[-–—]|to)\\s*[1-3]\\s*(?:years?|yrs?))\\b"
    );

    private final RoleClassificationService roleClassificationService;

    public CandidateEligibilityEvaluator(RoleClassificationService roleClassificationService) {
        this.roleClassificationService = roleClassificationService;
    }

    public EligibilityResult evaluate(
            Job job,
            boolean candidateIsFresher,
            Integer candidateGraduationYear,
            boolean candidateTargetsEngineeringOnly,
            String experienceFit,
            String locationFit,
            String workModeFit
    ) {
        if (job == null) {
            return new EligibilityResult(EligibilityStatus.INSUFFICIENT_DATA, "JOB_MISSING", "Job details unavailable.");
        }

        // 1. Role family guard: never recommend non-engineering or management roles as SWE opportunities.
        RoleClassification rc = roleClassificationService.classify(job.getTitle());
        if (candidateTargetsEngineeringOnly) {
            if (rc.family() == RoleFamily.NON_ENGINEERING) {
                return new EligibilityResult(EligibilityStatus.INELIGIBLE, "ROLE_FAMILY_MISMATCH",
                        "Non-engineering role (" + rc.roleType() + ") does not align with engineering preferences.");
            }
            if (rc.family() == RoleFamily.ENGINEERING_MANAGEMENT) {
                return new EligibilityResult(EligibilityStatus.INELIGIBLE, "LEADERSHIP_ROLE",
                        "Engineering management/leadership role is not suitable for an entry-level candidate.");
            }
        }

        // 2. Explicit location / work-mode mismatch.
        if ("MISMATCH".equalsIgnoreCase(locationFit)) {
            return new EligibilityResult(EligibilityStatus.INELIGIBLE, "LOCATION_MISMATCH",
                    "Job location is explicitly incompatible with candidate preferred locations.");
        }
        if ("MISMATCH".equalsIgnoreCase(workModeFit)) {
            return new EligibilityResult(EligibilityStatus.INELIGIBLE, "WORK_MODE_MISMATCH",
                    "Job work mode is explicitly incompatible with candidate work-mode preference.");
        }

        // 3. Explicit graduation year requirement check (never invent missing constraints).
        if (job.getGraduationYearMin() != null || job.getGraduationYearMax() != null) {
            if (candidateGraduationYear == null) {
                return new EligibilityResult(EligibilityStatus.INSUFFICIENT_DATA, "GRADUATION_YEAR_UNKNOWN",
                        "Job specifies a graduation year requirement, but candidate graduation year is missing.");
            }
            if (job.getGraduationYearMin() != null && candidateGraduationYear < job.getGraduationYearMin()) {
                return new EligibilityResult(EligibilityStatus.INELIGIBLE, "GRADUATION_YEAR_MISMATCH",
                        "Candidate graduation year (" + candidateGraduationYear + ") is earlier than required minimum (" + job.getGraduationYearMin() + ").");
            }
            if (job.getGraduationYearMax() != null && candidateGraduationYear > job.getGraduationYearMax()) {
                return new EligibilityResult(EligibilityStatus.INELIGIBLE, "GRADUATION_YEAR_MISMATCH",
                        "Candidate graduation year (" + candidateGraduationYear + ") is later than required maximum (" + job.getGraduationYearMax() + ").");
            }
        }

        // 4. Experience & seniority guard for freshers.
        if (candidateIsFresher) {
            if (rc.seniorOrLeadership() && !rc.internshipOrEntryHint()) {
                return new EligibilityResult(EligibilityStatus.INELIGIBLE, "SENIORITY_MISMATCH",
                        "Senior, staff, principal, or leadership title is not entry-level/fresher eligible.");
            }

            BigDecimal minYears = job.getExperienceMinYears();
            if (minYears != null && minYears.compareTo(BigDecimal.ONE) >= 0) {
                return new EligibilityResult(EligibilityStatus.INELIGIBLE, "EXPERIENCE_MISMATCH",
                        "Job requires at least " + minYears.stripTrailingZeros().toPlainString() + " year(s) of experience.");
            }

            if ("MISMATCH".equalsIgnoreCase(experienceFit)) {
                return new EligibilityResult(EligibilityStatus.INELIGIBLE, "EXPERIENCE_MISMATCH",
                        "Candidate experience is explicitly incompatible with job requirement.");
            }

            String desc = job.getDescription();
            if (desc != null && !desc.isBlank()) {
                String plain = desc.replaceAll("<[^>]+>", " ").replace("&nbsp;", " ");
                var mMand = MANDATORY_EXPERIENCE.matcher(plain);
                if (mMand.find()) {
                    int yrs = Integer.parseInt(mMand.group(1));
                    if (yrs >= 2) {
                        return new EligibilityResult(EligibilityStatus.INELIGIBLE, "MANDATORY_EXPERIENCE_MISMATCH",
                                "Job description states mandatory minimum " + yrs + "+ years of experience.");
                    }
                }
                if (FRESHER_FRIENDLY.matcher(plain).find() || rc.internshipOrEntryHint()) {
                    return new EligibilityResult(EligibilityStatus.ELIGIBLE, "FRESHER_ELIGIBLE",
                            "Posting explicitly welcomes fresh graduates, interns, or 0–3 years experience.");
                }
                if (PREFERRED_EXPERIENCE.matcher(plain).find()) {
                    return new EligibilityResult(EligibilityStatus.POTENTIALLY_ELIGIBLE, "PREFERRED_EXPERIENCE_ONLY",
                            "Experience requirement appears preferred/optional rather than mandatory.");
                }
            }

            if (minYears != null && minYears.compareTo(BigDecimal.ZERO) == 0) {
                return new EligibilityResult(EligibilityStatus.ELIGIBLE, "EXPLICIT_ZERO_EXPERIENCE",
                        "Job explicitly accepts 0 years of experience.");
            }
            if (rc.internshipOrEntryHint()) {
                return new EligibilityResult(EligibilityStatus.ELIGIBLE, "ENTRY_LEVEL_TITLE",
                        "Job title indicates an internship, graduate, or entry-level opportunity.");
            }
            return new EligibilityResult(EligibilityStatus.POTENTIALLY_ELIGIBLE, "EXPERIENCE_UNSPECIFIED",
                    "No mandatory experience barrier detected; verify posting eligibility details.");
        }

        if ("MISMATCH".equalsIgnoreCase(experienceFit)) {
            return new EligibilityResult(EligibilityStatus.INELIGIBLE, "EXPERIENCE_MISMATCH",
                    "Candidate experience is explicitly incompatible with job requirement.");
        }

        return new EligibilityResult(EligibilityStatus.ELIGIBLE, "COMPATIBLE",
                "No mandatory eligibility barrier detected.");
    }
}
