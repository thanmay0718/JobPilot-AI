package com.placementpilot.backend.matching;

import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobSkill;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.SkillRequirementType;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSkillRepository;
import com.placementpilot.backend.matching.client.AiMatchingClient;
import com.placementpilot.backend.matching.client.AiMatchingClient.AiMatchResult;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScorePayload;
import com.placementpilot.backend.matching.dto.MatchDtos.FactorResultDto;
import com.placementpilot.backend.matching.dto.MatchDtos.SkillComparisonDto;
import com.placementpilot.backend.matching.entity.AutoMatchEvaluation;
import com.placementpilot.backend.matching.entity.AutoMatchEvaluationStatus;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.repository.AutoMatchEvaluationRepository;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.scheduler.AutoMatchingScheduler;
import com.placementpilot.backend.matching.service.AutoMatchingService;
import com.placementpilot.backend.matching.service.AutoMatchingService.Counters;
import com.placementpilot.backend.matching.service.AutoMatchingService.Outcome;
import com.placementpilot.backend.matching.service.JobMatchingService;
import com.placementpilot.backend.profile.entity.ExperienceLevel;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseResult;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.ResumeParseResultRepository;
import com.placementpilot.backend.profile.entity.ResumeCollection;
import com.placementpilot.backend.profile.repository.ResumeCollectionRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.skill.entity.JobPreference;
import com.placementpilot.backend.skill.entity.PreferredLocation;
import com.placementpilot.backend.skill.entity.PreferredRole;
import com.placementpilot.backend.skill.entity.RemotePreference;
import com.placementpilot.backend.skill.entity.Skill;
import com.placementpilot.backend.skill.entity.SkillCategory;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.skill.repository.PreferredLocationRepository;
import com.placementpilot.backend.skill.repository.PreferredRoleRepository;
import com.placementpilot.backend.skill.repository.SkillRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class AutoMatchingEngineIntegrationTest {

    @Autowired
    private ApplicationContext applicationContext;
    @Autowired
    private AutoMatchingService autoMatchingService;
    @Autowired
    private JobMatchingService jobMatchingService;
    @Autowired
    private AutoMatchingProperties autoMatchingProperties;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserProfileRepository userProfileRepository;
    @Autowired
    private JobPreferenceRepository jobPreferenceRepository;
    @Autowired
    private PreferredRoleRepository preferredRoleRepository;
    @Autowired
    private PreferredLocationRepository preferredLocationRepository;
    @Autowired
    private ResumeRepository resumeRepository;
    @Autowired
    private ResumeCollectionRepository resumeCollectionRepository;
    @Autowired
    private ResumeParseResultRepository resumeParseResultRepository;
    @Autowired
    private CompanyRepository companyRepository;
    @Autowired
    private JobRepository jobRepository;
    @Autowired
    private JobLocationRepository jobLocationRepository;
    @Autowired
    private SkillRepository skillRepository;
    @Autowired
    private JobSkillRepository jobSkillRepository;
    @Autowired
    private JobMatchRepository jobMatchRepository;
    @Autowired
    private AutoMatchEvaluationRepository evaluationRepository;

    @MockitoBean
    private AiMatchingClient aiMatchingClient;

    @BeforeEach
    void setUp() {
        reset(aiMatchingClient);
        autoMatchingProperties.setMaxRetries(3);
        autoMatchingProperties.setRetryBaseDelaySeconds(60);
        autoMatchingProperties.setAlgorithmVersion("v1.0.0-deterministic");
    }

    @Test
    void schedulerBeanIsNotRegisteredWhenDisabled() {
        assertThat(applicationContext.getBeansOfType(AutoMatchingScheduler.class)).isEmpty();
    }

    @Test
    void automaticMatchingScoresEligibleJobAndSkipsUnchangedOnRepeat() {
        User user = createActiveCandidateWithParsedResume("auto1");
        Job job = createActiveJob("Java Backend Developer", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.ACTIVE);

        when(aiMatchingClient.scoreMatch(any())).thenReturn(AiMatchResult.success(
                samplePayload("92.50", "HIGH", "100.00", "MATCHED", "MATCHED", "MATCHED", "v1.0.0-deterministic")));

        Counters first = new Counters();
        Outcome out1 = autoMatchingService.evaluatePair(user.getId(), job.getId(), first);
        assertThat(out1).isEqualTo(Outcome.CALCULATED);
        verify(aiMatchingClient, times(1)).scoreMatch(any());

        JobMatch saved = jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(user.getId(), job.getId()).orElseThrow();
        assertThat(saved.getMatchScore()).isEqualByComparingTo("92.50");
        assertThat(saved.getQualificationStatus()).isEqualTo(MatchQualificationStatus.QUALIFIED);
        assertThat(saved.getInputFingerprint()).hasSize(64);

        // Repeat with unchanged inputs -> zero additional AI calls, no duplicates.
        Counters second = new Counters();
        Outcome out2 = autoMatchingService.evaluatePair(user.getId(), job.getId(), second);
        assertThat(out2).isEqualTo(Outcome.SKIPPED_UNCHANGED);
        verify(aiMatchingClient, times(1)).scoreMatch(any());
        assertThat(jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(user.getId(), job.getId())).hasSize(1);
    }

    @Test
    void irrelevantLastSeenAtChangeDoesNotTriggerReEvaluation() {
        User user = createActiveCandidateWithParsedResume("lastseen");
        Job job = createActiveJob("Java Backend Developer", RoleCategory.JAVA_BACKEND_DEVELOPER, "Bengaluru", WorkMode.HYBRID, JobStatus.ACTIVE);

        when(aiMatchingClient.scoreMatch(any())).thenReturn(AiMatchResult.success(
                samplePayload("88.00", "HIGH", "100.00", "MATCHED", "MATCHED", "MATCHED", "v1.0.0-deterministic")));

        autoMatchingService.evaluatePair(user.getId(), job.getId(), new Counters());
        verify(aiMatchingClient, times(1)).scoreMatch(any());

        // Routine collection metadata refresh (only lastSeenAt updated).
        job.recordSuccessfulObservation(Instant.now().plusSeconds(300));
        jobRepository.saveAndFlush(job);

        Outcome after = autoMatchingService.evaluatePair(user.getId(), job.getId(), new Counters());
        assertThat(after).isEqualTo(Outcome.SKIPPED_UNCHANGED);
        verify(aiMatchingClient, times(1)).scoreMatch(any());
    }

    @Test
    void skipsExpiredInactiveMissingResumeAndUnparsedResumeSafely() {
        User noResume = createActiveCandidateWithoutResume("nores");
        User unparsed = createActiveCandidateWithUnparsedResume("unparsed");
        User inactive = createActiveCandidateWithParsedResume("inactive");
        inactive.setAccountStatus(AccountStatus.SUSPENDED);
        userRepository.saveAndFlush(inactive);

        Job activeJob = createActiveJob("Java Backend Developer", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.ACTIVE);
        Job expiredJob = createActiveJob("Expired Java Dev", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.EXPIRED);

        User activeUser = createActiveCandidateWithParsedResume("activeexp");

        assertThat(autoMatchingService.evaluatePair(noResume.getId(), activeJob.getId(), new Counters()))
                .isEqualTo(Outcome.SKIPPED_INELIGIBLE);
        assertThat(autoMatchingService.evaluatePair(unparsed.getId(), activeJob.getId(), new Counters()))
                .isEqualTo(Outcome.SKIPPED_INELIGIBLE);
        assertThat(autoMatchingService.evaluatePair(inactive.getId(), activeJob.getId(), new Counters()))
                .isEqualTo(Outcome.SKIPPED_INELIGIBLE);
        assertThat(autoMatchingService.evaluatePair(activeUser.getId(), expiredJob.getId(), new Counters()))
                .isEqualTo(Outcome.SKIPPED_INELIGIBLE);

        assertThat(evaluationRepository.findByUserIdAndJobId(noResume.getId(), activeJob.getId()).orElseThrow().getSkipReason())
                .isEqualTo("MISSING_RESUME");
        assertThat(evaluationRepository.findByUserIdAndJobId(unparsed.getId(), activeJob.getId()).orElseThrow().getSkipReason())
                .isEqualTo("RESUME_NOT_PARSED");
        verifyNoInteractions(aiMatchingClient);
    }

    @Test
    void resumeReparseAndJobSkillUpdateAndAlgoVersionChangeTriggerReEvaluationPreservingHistory() {
        User user = createActiveCandidateWithParsedResume("reval");
        Job job = createActiveJob("Java Backend Developer", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.ACTIVE);

        when(aiMatchingClient.scoreMatch(any())).thenReturn(AiMatchResult.success(
                samplePayload("80.00", "HIGH", "100.00", "MATCHED", "MATCHED", "MATCHED", "v1.0.0-deterministic")));

        assertThat(autoMatchingService.evaluatePair(user.getId(), job.getId(), new Counters())).isEqualTo(Outcome.CALCULATED);

        // 1. Resume re-parse updates parsedAt -> new fingerprint -> re-evaluates & preserves history.
        Resume resume = resumeRepository.findByUserIdAndPrimaryTrue(user.getId()).orElseThrow();
        ResumeParseResult pr = resumeParseResultRepository.findByResumeId(resume.getId()).orElseThrow();
        pr.setParsedAt(Instant.now().plusSeconds(10));
        resumeParseResultRepository.saveAndFlush(pr);
        jobMatchingService.markStaleForUser(user.getId());

        when(aiMatchingClient.scoreMatch(any())).thenReturn(AiMatchResult.success(
                samplePayload("89.00", "HIGH", "100.00", "MATCHED", "MATCHED", "MATCHED", "v1.0.0-deterministic")));
        assertThat(autoMatchingService.evaluatePair(user.getId(), job.getId(), new Counters())).isEqualTo(Outcome.CALCULATED);
        assertThat(jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(user.getId(), job.getId())).hasSize(2);

        // 2. Job skill change -> re-evaluates.
        Skill extra = createUniqueSkill("Docker");
        JobSkill js = new JobSkill();
        js.setJob(job);
        js.setSkill(extra);
        js.setRequirementType(SkillRequirementType.REQUIRED);
        jobSkillRepository.saveAndFlush(js);
        assertThat(autoMatchingService.evaluatePair(user.getId(), job.getId(), new Counters())).isEqualTo(Outcome.CALCULATED);
        assertThat(jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(user.getId(), job.getId())).hasSize(3);

        // 3. Algorithm version change -> re-evaluates.
        autoMatchingProperties.setAlgorithmVersion("v1.1.0-test");
        assertThat(autoMatchingService.evaluatePair(user.getId(), job.getId(), new Counters())).isEqualTo(Outcome.CALCULATED);
        assertThat(jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(user.getId(), job.getId())).hasSize(4);
    }

    @Test
    void resumeChangeDuringAiCallDiscardsObsoleteResult() {
        User user = createActiveCandidateWithParsedResume("race");
        Job job = createActiveJob("Java Backend Developer", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.ACTIVE);

        Resume resume = resumeRepository.findByUserIdAndPrimaryTrue(user.getId()).orElseThrow();
        ResumeParseResult pr = resumeParseResultRepository.findByResumeId(resume.getId()).orElseThrow();

        // Simulate resume re-parse happening while AI HTTP call is in flight.
        when(aiMatchingClient.scoreMatch(any())).thenAnswer(inv -> {
            ResumeParseResult current = resumeParseResultRepository.findById(pr.getId()).orElseThrow();
            current.setParsedAt(Instant.now().plusSeconds(60));
            resumeParseResultRepository.saveAndFlush(current);
            return AiMatchResult.success(
                    samplePayload("91.00", "HIGH", "100.00", "MATCHED", "MATCHED", "MATCHED", "v1.0.0-deterministic"));
        });

        Outcome out = autoMatchingService.evaluatePair(user.getId(), job.getId(), new Counters());
        assertThat(out).isEqualTo(Outcome.OBSOLETE_DISCARDED);
        assertThat(jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(user.getId(), job.getId())).isEmpty();
        assertThat(evaluationRepository.findByUserIdAndJobId(user.getId(), job.getId()).orElseThrow().getStatus())
                .isEqualTo(AutoMatchEvaluationStatus.SUPERSEDED);
    }

    @Test
    void jobExpirationDuringAiCallPreventsPublication() {
        User user = createActiveCandidateWithParsedResume("exp_race");
        Job job = createActiveJob("Java Backend Developer", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.ACTIVE);

        when(aiMatchingClient.scoreMatch(any())).thenAnswer(inv -> {
            Job current = jobRepository.findById(job.getId()).orElseThrow();
            current.markExpired(Instant.now());
            jobRepository.saveAndFlush(current);
            return AiMatchResult.success(
                    samplePayload("90.00", "HIGH", "100.00", "MATCHED", "MATCHED", "MATCHED", "v1.0.0-deterministic"));
        });

        Outcome out = autoMatchingService.evaluatePair(user.getId(), job.getId(), new Counters());
        assertThat(out).isEqualTo(Outcome.OBSOLETE_DISCARDED);
        assertThat(jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(user.getId(), job.getId())).isEmpty();
    }

    @Test
    void transientOutageSchedulesBoundedRetriesAndNonRetryableFailsImmediately() {
        User user = createActiveCandidateWithParsedResume("retry");
        Job retryJob = createActiveJob("Java Backend Retry", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.ACTIVE);
        Job badReqJob = createActiveJob("Java Backend BadReq", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.ACTIVE);

        when(aiMatchingClient.scoreMatch(any())).thenReturn(
                AiMatchResult.failure("AI_SERVICE_UNAVAILABLE", "AI service down.", true));
        assertThat(autoMatchingService.evaluatePair(user.getId(), retryJob.getId(), new Counters()))
                .isEqualTo(Outcome.RETRY_SCHEDULED);
        AutoMatchEvaluation ev = evaluationRepository.findByUserIdAndJobId(user.getId(), retryJob.getId()).orElseThrow();
        assertThat(ev.getStatus()).isEqualTo(AutoMatchEvaluationStatus.RETRY_SCHEDULED);
        assertThat(ev.getAttemptCount()).isEqualTo(1);
        assertThat(ev.getNextRetryAt()).isAfter(Instant.now());

        // Calling again before nextRetryAt skips cleanly (no retry storm).
        assertThat(autoMatchingService.evaluatePair(user.getId(), retryJob.getId(), new Counters()))
                .isEqualTo(Outcome.SKIPPED_UNCHANGED);
        verify(aiMatchingClient, times(1)).scoreMatch(any());

        // Non-retryable 400 fails immediately without scheduling retry.
        when(aiMatchingClient.scoreMatch(any())).thenReturn(
                AiMatchResult.failure("AI_SERVICE_HTTP_400", "Invalid payload.", false));
        assertThat(autoMatchingService.evaluatePair(user.getId(), badReqJob.getId(), new Counters()))
                .isEqualTo(Outcome.FAILED);
        AutoMatchEvaluation badEv = evaluationRepository.findByUserIdAndJobId(user.getId(), badReqJob.getId()).orElseThrow();
        assertThat(badEv.getStatus()).isEqualTo(AutoMatchEvaluationStatus.FAILED);
        assertThat(badEv.getNextRetryAt()).isNull();
    }

    @Test
    void restartRecoveryResetsStuckProcessingRecords() {
        User user = createActiveCandidateWithParsedResume("recover");
        Job job = createActiveJob("Java Backend Recover", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.ACTIVE);

        AutoMatchEvaluation stuck = new AutoMatchEvaluation();
        stuck.setUser(user);
        stuck.setJob(job);
        stuck.setInputFingerprint(sha256("stuck-" + UUID.randomUUID()));
        stuck.setStatus(AutoMatchEvaluationStatus.PROCESSING);
        stuck.setAttemptCount(1);
        stuck.setMaxAttempts(3);
        stuck.setLockedAt(Instant.now().minusSeconds(3600));
        evaluationRepository.saveAndFlush(stuck);

        int recovered = autoMatchingService.recoverStaleProcessing();
        assertThat(recovered).isGreaterThanOrEqualTo(1);

        AutoMatchEvaluation after = evaluationRepository.findById(stuck.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(AutoMatchEvaluationStatus.RETRY_SCHEDULED);
        assertThat(after.getLockedAt()).isNull();
        assertThat(after.getNextRetryAt()).isNotNull();
    }

    @Test
    void manualAndAutomaticMatchingCoexistSafely() {
        User user = createActiveCandidateWithParsedResume("coexist");
        Job job = createActiveJob("Java Backend Coexist", RoleCategory.JAVA_BACKEND_DEVELOPER, "Hyderabad", WorkMode.HYBRID, JobStatus.ACTIVE);

        when(aiMatchingClient.scoreMatch(any())).thenReturn(AiMatchResult.success(
                samplePayload("86.00", "HIGH", "100.00", "MATCHED", "MATCHED", "MATCHED", "v1.0.0-deterministic")));

        // Manual match first.
        jobMatchingService.scoreJobForUser(user.getId(), job.getId(), null);
        verify(aiMatchingClient, times(1)).scoreMatch(any());

        // Auto-match sees identical fingerprint and skips without duplicating.
        Outcome out = autoMatchingService.evaluatePair(user.getId(), job.getId(), new Counters());
        assertThat(out).isEqualTo(Outcome.SKIPPED_UNCHANGED);
        verify(aiMatchingClient, times(1)).scoreMatch(any());
        assertThat(jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(user.getId(), job.getId())).hasSize(1);
    }

    private User createActiveCandidateWithParsedResume(String prefix) {
        User user = createActiveCandidateWithoutResume(prefix);
        ResumeCollection rc = new ResumeCollection();
        rc.setUser(user);
        rc.setDisplayName("resume.pdf");
        rc.setNextVersionNumber(2);
        rc = resumeCollectionRepository.saveAndFlush(rc);

        Resume resume = new Resume();
        resume.setUser(user);
        resume.setCollection(rc);
        resume.setDisplayName("resume.pdf");
        resume.setVersionNumber(1);
        resume.setFileName("resume.pdf");
        resume.setContentType("application/pdf");
        resume.setFileSizeBytes(1024L);
        resume.setStorageProvider(ResumeStorageProvider.LOCAL);
        resume.setStorageKey("test/" + UUID.randomUUID() + ".pdf");
        resume.setChecksumSha256(sha256(prefix + UUID.randomUUID()));
        resume.setUploadedAt(Instant.now());
        resume.setPrimary(true);
        resume.setParseStatus(ResumeParseStatus.PARSED);
        resume.setParsedAt(Instant.now());
        resume = resumeRepository.saveAndFlush(resume);

        ResumeParseResult pr = new ResumeParseResult();
        pr.setResume(resume);
        pr.setParserVersion("1.0.0");
        pr.setParseStatus(ResumeParseStatus.PARSED);
        pr.setDetectedFormat("PDF");
        pr.setOverallConfidence("HIGH");
        pr.setTotalExperienceMonths(0);
        pr.setExperienceDurationStatus("COMPUTED");
        pr.setParsedPayloadJson("{\"skills\":[{\"name\":\"Java\",\"normalizedName\":\"java\"},{\"name\":\"Spring Boot\",\"normalizedName\":\"spring boot\"}]}");
        pr.setWarningsJson("[]");
        pr.setParsedAt(Instant.now());
        resumeParseResultRepository.saveAndFlush(pr);
        return user;
    }

    private User createActiveCandidateWithUnparsedResume(String prefix) {
        User user = createActiveCandidateWithoutResume(prefix);
        ResumeCollection rc = new ResumeCollection();
        rc.setUser(user);
        rc.setDisplayName("resume.pdf");
        rc.setNextVersionNumber(2);
        rc = resumeCollectionRepository.saveAndFlush(rc);

        Resume resume = new Resume();
        resume.setUser(user);
        resume.setCollection(rc);
        resume.setDisplayName("resume.pdf");
        resume.setVersionNumber(1);
        resume.setFileName("resume.pdf");
        resume.setContentType("application/pdf");
        resume.setFileSizeBytes(1024L);
        resume.setStorageProvider(ResumeStorageProvider.LOCAL);
        resume.setStorageKey("test/" + UUID.randomUUID() + ".pdf");
        resume.setChecksumSha256(sha256(prefix + UUID.randomUUID()));
        resume.setUploadedAt(Instant.now());
        resume.setPrimary(true);
        resume.setParseStatus(ResumeParseStatus.PENDING);
        resumeRepository.saveAndFlush(resume);
        return user;
    }

    private User createActiveCandidateWithoutResume(String prefix) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setEmail(prefix + "-" + suffix + "@example.com");
        user.setPasswordHash("hashed");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user = userRepository.saveAndFlush(user);

        UserProfile profile = new UserProfile();
        profile.setUser(user);
        profile.setFullName("Candidate " + suffix);
        profile.setExperienceLevel(ExperienceLevel.FRESHER);
        profile.setTotalExperienceYears(BigDecimal.ZERO);
        profile.setGraduationYear((short) 2025);
        userProfileRepository.saveAndFlush(profile);

        JobPreference pref = new JobPreference();
        pref.setUser(user);
        pref.setRemotePreference(RemotePreference.ANY);
        pref.setMinMatchScore((short) 75);
        jobPreferenceRepository.saveAndFlush(pref);

        PreferredRole role = new PreferredRole();
        role.setUser(user);
        role.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        role.setPriorityRank((short) 1);
        preferredRoleRepository.saveAndFlush(role);

        PreferredLocation loc = new PreferredLocation();
        loc.setUser(user);
        loc.setCity("Hyderabad");
        loc.setState("Telangana");
        loc.setCountryCode("IN");
        preferredLocationRepository.saveAndFlush(loc);
        return user;
    }

    private Job createActiveJob(String title, RoleCategory role, String city, WorkMode wm, JobStatus status) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Company company = new Company();
        company.setSlug("comp-" + suffix);
        company.setName("Company " + suffix);
        company.setNormalizedName("company " + suffix);
        company.setOfficialWebsite("https://comp-" + suffix + ".example.com");
        company.setNormalizedDomain("comp-" + suffix + ".example.com");
        company.setCareersUrl("https://comp-" + suffix + ".example.com/careers");
        company.setHeadquartersLocation("Hyderabad, India");
        company.setIndustry(CompanyIndustry.PRODUCT_TECH);
        company.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        company.setActive(true);
        company = companyRepository.saveAndFlush(company);

        Instant now = Instant.now();
        Job job = new Job();
        job.setCompany(company);
        job.setCanonicalUrl("https://comp-" + suffix + ".example.com/jobs/1");
        job.setCanonicalUrlHash(sha256("url-" + suffix));
        job.setDedupFingerprint(sha256("fp-" + suffix));
        job.setTitle(title);
        job.setNormalizedTitle(title.toLowerCase());
        job.setRoleCategory(role);
        job.setWorkMode(wm);
        job.setEmploymentType(JobEmploymentType.FULL_TIME);
        job.setExperienceMinYears(BigDecimal.ZERO);
        job.setExperienceMaxYears(new BigDecimal("2.0"));
        job.setDescription("Build Java Spring Boot APIs.");
        job.setStatus(status);
        job.setFirstSeenAt(now.minusSeconds(3600));
        job.setLastSeenAt(now.minusSeconds(60));
        if (status == JobStatus.EXPIRED) {
            job.setExpiredAt(now.minusSeconds(30));
        }
        job = jobRepository.saveAndFlush(job);

        JobLocation loc = new JobLocation();
        loc.setJob(job);
        loc.setCity(city);
        loc.setCountryCode("IN");
        loc.setRemote(wm == WorkMode.REMOTE);
        loc.setRawLocationText(city + ", India");
        jobLocationRepository.saveAndFlush(loc);

        Skill javaSkill = createUniqueSkill("Java");
        JobSkill js = new JobSkill();
        js.setJob(job);
        js.setSkill(javaSkill);
        js.setRequirementType(SkillRequirementType.REQUIRED);
        jobSkillRepository.saveAndFlush(js);
        return job;
    }

    private Skill createUniqueSkill(String name) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Skill s = new Skill();
        s.setName(name);
        s.setNormalizedName(name.toLowerCase() + "-auto-" + suffix);
        s.setCategory(SkillCategory.TECHNICAL);
        return skillRepository.saveAndFlush(s);
    }

    private AiMatchScorePayload samplePayload(
            String score, String confidence, String completeness,
            String expFit, String locFit, String wmFit, String algoVersion
    ) {
        return new AiMatchScorePayload(
                algoVersion,
                new BigDecimal(score),
                new BigDecimal("90.00"),
                new BigDecimal("100.00"),
                new BigDecimal(completeness),
                confidence,
                expFit,
                locFit,
                wmFit,
                "UNKNOWN",
                new SkillComparisonDto(List.of("Java"), List.of(), List.of(), List.of()),
                List.of(new FactorResultDto("SKILLS", 55.0, "MATCHED", 90.0, "Matched required skills.")),
                List.of(),
                "Strong deterministic match.",
                "Required matched: Java",
                "No missing required skills.",
                "Experience: " + expFit + " | Location: " + locFit
        );
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
