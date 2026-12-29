package com.placementpilot.backend.matching;

import com.placementpilot.backend.job.collection.normalization.JobSkillExtractorService;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService.DetailedRoleType;
import com.placementpilot.backend.job.collection.normalization.RoleClassificationService.RoleFamily;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.dto.MatchDtos.FactorResultDto;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.service.CandidateEligibilityEvaluator;
import com.placementpilot.backend.matching.service.CandidateEligibilityEvaluator.EligibilityStatus;
import com.placementpilot.backend.matching.service.MatchQualityEvaluator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reproducible 40+ scenario regression benchmark covering role classification,
 * fresher eligibility intelligence, skill extraction false-positive guards,
 * explicit zero threshold, zero scores, stale matches, and expired jobs.
 */
class MatchingQualityBenchmarkTest {

    private final RoleClassificationService roleClassifier = new RoleClassificationService();
    private final CandidateEligibilityEvaluator eligibilityEvaluator = new CandidateEligibilityEvaluator(roleClassifier);
    private final JobSkillExtractorService skillExtractor = new JobSkillExtractorService();

    private MatchQualityEvaluator qualityEvaluator() {
        AutoMatchingProperties props = new AutoMatchingProperties();
        props.setDefaultMinMatchScore(60);
        props.setDefaultMinConfidence("MEDIUM");
        props.setDefaultMinDataCompleteness(BigDecimal.valueOf(70));
        MatchQualityEvaluator eval = new MatchQualityEvaluator(props);
        eval.setRoleClassificationService(roleClassifier);
        return eval;
    }

    @ParameterizedTest(name = "role[{index}]: {0} -> {1} ({2}, senior={3})")
    @CsvSource({
            "Software Engineer (India), SOFTWARE_ENGINEER, ENGINEERING, false",
            "Software Development Engineer 1, SOFTWARE_ENGINEER, ENGINEERING, false",
            "Java Backend Developer, JAVA_DEVELOPER, ENGINEERING, false",
            "Backend Developer, BACKEND_DEVELOPER, ENGINEERING, false",
            "Full Stack Developer, FULL_STACK_DEVELOPER, ENGINEERING, false",
            "Frontend Developer, FRONTEND_DEVELOPER, ENGINEERING, false",
            "Mobile Developer - Android, MOBILE_DEVELOPER, ENGINEERING, false",
            "Data Engineer, DATA_ENGINEER, ENGINEERING, false",
            "Machine Learning Engineer, MACHINE_LEARNING_ENGINEER, ENGINEERING, false",
            "AI Engineer, AI_ENGINEER, ENGINEERING, false",
            "DevOps Engineer, DEVOPS_ENGINEER, ENGINEERING, false",
            "Cloud Engineer, CLOUD_ENGINEER, ENGINEERING, false",
            "Security Engineer, SECURITY_ENGINEER, ENGINEERING, false",
            "QA Automation Engineer, QA_AUTOMATION_ENGINEER, ENGINEERING, false",
            "Platform Engineer, PLATFORM_ENGINEER, ENGINEERING, false",
            "Software Engineering Intern, SOFTWARE_ENGINEERING_INTERN, ENGINEERING, false",
            "Graduate Engineer Trainee, GRADUATE_ENGINEER_TRAINEE, ENGINEERING, false",
            "Senior Java Developer, JAVA_DEVELOPER, ENGINEERING, true",
            "Staff Software Engineer, SOFTWARE_ENGINEER, ENGINEERING, true",
            "Engineering Manager, ENGINEERING_MANAGER, ENGINEERING_MANAGEMENT, true",
            "Founding Forward Deployed Engineer, FORWARD_DEPLOYED_ENGINEER, TECHNICAL_CUSTOMER_FACING, true",
            "Strategic Solutions Engineer, SOLUTIONS_ENGINEER, TECHNICAL_CUSTOMER_FACING, false",
            "Sales Engineer, SALES_ENGINEER, TECHNICAL_CUSTOMER_FACING, false",
            "Technical Consultant, TECHNICAL_CONSULTANT, TECHNICAL_CUSTOMER_FACING, false",
            "Technical Support Engineer, TECHNICAL_SUPPORT_ENGINEER, TECHNICAL_CUSTOMER_FACING, false",
            "Regional Vice President, EXECUTIVE_LEADERSHIP, NON_ENGINEERING, true",
            "Enterprise Account Executive, SALES, NON_ENGINEERING, false",
            "Business Development Manager, BUSINESS_DEVELOPMENT, NON_ENGINEERING, true",
            "Field Marketing Manager, MARKETING, NON_ENGINEERING, true",
            "HR Manager - Bangalore, HUMAN_RESOURCES, NON_ENGINEERING, true",
            "Recruiting Coordinator, RECRUITMENT, NON_ENGINEERING, false",
            "Accounts Receivable Executive, FINANCE, NON_ENGINEERING, false",
            "Legal & Compliance Manager, LEGAL, NON_ENGINEERING, true",
            "Customer Support Representative, CUSTOMER_SUPPORT, NON_ENGINEERING, false",
            "Key Account Manager, ACCOUNT_MANAGEMENT, NON_ENGINEERING, true",
            "Product Designer II, DESIGN, NON_ENGINEERING, false",
            "Marketing Intern, MARKETING, NON_ENGINEERING, false",
            "Completely Unrecognized Mystery Title, UNKNOWN, UNKNOWN, false"
    })
    void classifies38RealWorldRoleTitlesAccurately(
            String title,
            DetailedRoleType expectedType,
            RoleFamily expectedFamily,
            boolean expectedSenior
    ) {
        var rc = roleClassifier.classify(title);
        assertThat(rc.roleType()).as("roleType for '%s'", title).isEqualTo(expectedType);
        assertThat(rc.family()).as("family for '%s'", title).isEqualTo(expectedFamily);
        assertThat(rc.seniorOrLeadership()).as("senior for '%s'", title).isEqualTo(expectedSenior);
    }

    @Test
    void fresherEligibilityHandlesMandatoryVsPreferredGraduationAndNonEngineering() {
        Job fresherJava = job("Java Backend Developer", "Fresh graduates welcome. 0-1 years. Required: Java, Spring Boot.", null, null);
        assertThat(eligibilityEvaluator.evaluate(fresherJava, true, 2027, true, "UNKNOWN", "MATCHED", "MATCHED").status())
                .isEqualTo(EligibilityStatus.ELIGIBLE);

        Job mandatoryThreeYrs = job("Software Engineer", "Minimum 3 years of professional experience required.", null, null);
        assertThat(eligibilityEvaluator.evaluate(mandatoryThreeYrs, true, 2027, true, "UNKNOWN", "MATCHED", "MATCHED").status())
                .isEqualTo(EligibilityStatus.INELIGIBLE);

        Job preferredExp = job("Software Engineer", "Preferred: 2 years experience with React.", null, null);
        assertThat(eligibilityEvaluator.evaluate(preferredExp, true, 2027, true, "UNKNOWN", "MATCHED", "MATCHED").status())
                .isEqualTo(EligibilityStatus.POTENTIALLY_ELIGIBLE);

        Job wrongBatch = job("Graduate Engineer Trainee", "2025 batch only.", null, null);
        wrongBatch.setGraduationYearMin((short) 2025);
        wrongBatch.setGraduationYearMax((short) 2025);
        assertThat(eligibilityEvaluator.evaluate(wrongBatch, true, 2027, true, "UNKNOWN", "MATCHED", "MATCHED").status())
                .isEqualTo(EligibilityStatus.INELIGIBLE);

        Job salesVp = job("Regional Vice President, TOLA", "Drive enterprise revenue.", null, null);
        assertThat(eligibilityEvaluator.evaluate(salesVp, true, 2027, true, "UNKNOWN", "MATCHED", "MATCHED").status())
                .isEqualTo(EligibilityStatus.INELIGIBLE);

        Job engMgr = job("Engineering Manager", "Lead 12 backend engineers.", null, null);
        assertThat(eligibilityEvaluator.evaluate(engMgr, true, 2027, true, "UNKNOWN", "MATCHED", "MATCHED").status())
                .isEqualTo(EligibilityStatus.INELIGIBLE);

        Job seniorRole = job("Senior Software Engineer", "Own distributed systems.", null, null);
        assertThat(eligibilityEvaluator.evaluate(seniorRole, true, 2027, true, "UNKNOWN", "MATCHED", "MATCHED").status())
                .isEqualTo(EligibilityStatus.INELIGIBLE);

        Job remoteWrongCountry = job("Software Engineer", "Remote US.", null, null);
        assertThat(eligibilityEvaluator.evaluate(remoteWrongCountry, true, 2027, true, "UNKNOWN", "MISMATCH", "MATCHED").status())
                .isEqualTo(EligibilityStatus.INELIGIBLE);
    }

    @Test
    void qualityEvaluatorBlocksNonEngineeringAndStaleAndExpiredEvenWith100PercentScore() {
        MatchQualityEvaluator eval = qualityEvaluator();
        List<FactorResultDto> strongSkills = List.of(new FactorResultDto("SKILLS", 55.0, "MATCHED", 100.0, "Matched"));

        JobMatch match = new JobMatch();
        match.setLatest(true);
        match.setStale(false);
        match.setMatchScore(BigDecimal.valueOf(100));
        match.setDataCompletenessScore(BigDecimal.valueOf(85));
        match.setConfidenceLevel("HIGH");

        Job ae = job("Enterprise Account Executive", "SaaS sales.", null, null);
        assertThat(eval.evaluate(match, ae, "UNKNOWN", "MATCHED", "MATCHED", strongSkills, List.of(), 60, Instant.now()).status())
                .isNotEqualTo(MatchQualificationStatus.QUALIFIED);

        Job em = job("Engineering Manager", "People management.", null, null);
        assertThat(eval.evaluate(match, em, "UNKNOWN", "MATCHED", "MATCHED", strongSkills, List.of(), 60, Instant.now()).status())
                .isEqualTo(MatchQualificationStatus.EXPERIENCE_MISMATCH);

        Job expired = job("Software Engineer", "Java, Spring Boot.", null, null);
        expired.setStatus(JobStatus.EXPIRED);
        assertThat(eval.evaluate(match, expired, "UNKNOWN", "MATCHED", "MATCHED", strongSkills, List.of(), 60, Instant.now()).status())
                .isEqualTo(MatchQualificationStatus.INACTIVE_JOB);

        match.setStale(true);
        Job active = job("Software Engineer", "Java, Spring Boot.", null, null);
        assertThat(eval.evaluate(match, active, "UNKNOWN", "MATCHED", "MATCHED", strongSkills, List.of(), 60, Instant.now()).status())
                .isEqualTo(MatchQualificationStatus.STALE_MATCH);

        // Valid zero-percent score with explicit zero threshold
        match.setStale(false);
        match.setMatchScore(BigDecimal.ZERO);
        List<FactorResultDto> zeroSkills = List.of(new FactorResultDto("SKILLS", 55.0, "MISMATCH", 0.0, "0/3 matched"));
        assertThat(eval.evaluate(match, active, "MATCHED", "MATCHED", "MATCHED", zeroSkills, List.of(), 0, Instant.now()).status())
                .isEqualTo(MatchQualificationStatus.QUALIFIED);
    }

    @Test
    void skillExtractorIgnoresNoisyGitHubBoilerplateAndRestEnglishWords() {
        String gleanBoilerplate = "We integrate with Slack, Google Drive, ServiceNow, Zendesk, GitHub, and many more. Enjoy some rest on weekends.";
        var skills = skillExtractor.extract(gleanBoilerplate);
        assertThat(skills).isEmpty();

        String realBackend = "Required: Java, Spring Boot, PostgreSQL, REST APIs, Kubernetes (K8s), AWS. Preferred: TypeScript, React.";
        var extracted = skillExtractor.extract(realBackend).stream()
                .map(JobSkillExtractorService.ExtractedSkill::normalizedName)
                .toList();
        assertThat(extracted).contains("java", "spring boot", "postgresql", "rest", "kubernetes", "aws", "typescript", "react");
        assertThat(extracted).doesNotContain("javascript", "spring", "react native", "go", "github");
    }

    private static Job job(String title, String description, BigDecimal expMin, BigDecimal expMax) {
        Job j = new Job();
        j.setTitle(title);
        j.setDescription(description);
        j.setStatus(JobStatus.ACTIVE);
        j.setExperienceMinYears(expMin);
        j.setExperienceMaxYears(expMax);
        return j;
    }
}
