package com.placementpilot.backend.matching.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceConflictException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.application.entity.SavedJob;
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
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchCandidateInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchJobInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchLocationInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScorePayload;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScoreRequest;
import com.placementpilot.backend.matching.dto.MatchDtos.JobMatchAnalysisResponse;
import com.placementpilot.backend.matching.dto.MatchDtos.JobMatchResponse;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchDetailsPayload;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchExplanationDto;
import com.placementpilot.backend.matching.dto.MatchDtos.SkillComparisonDto;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.entity.MatchingAlgorithmVersion;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import com.placementpilot.backend.matching.repository.MatchingAlgorithmVersionRepository;
import com.placementpilot.backend.matching.service.MatchQualityEvaluator.QualificationResult;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedResumeDataDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedSkillDto;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseResult;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.ResumeParseResultRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.skill.entity.JobPreference;
import com.placementpilot.backend.skill.entity.PreferredLocation;
import com.placementpilot.backend.skill.entity.PreferredRole;
import com.placementpilot.backend.skill.entity.UserSkill;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.skill.repository.PreferredLocationRepository;
import com.placementpilot.backend.skill.repository.PreferredRoleRepository;
import com.placementpilot.backend.skill.repository.UserSkillRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Orchestrates explainable, versioned resume-to-job matching while keeping PostgreSQL
 * ownership strictly in {@code backend/} and preserving match history.
 */
@Service
public class JobMatchingService {

    private static final Logger log = LoggerFactory.getLogger(JobMatchingService.class);
    public static final String DEFAULT_ALGO_VERSION = "v1.0.0-deterministic";
    private static final String DEFAULT_ALGO_DESCRIPTION =
            "Deterministic explainable matching using normalized required/preferred skills, role, experience, and location/work-mode fit with uncertainty tracking.";

    private final JobMatchRepository jobMatchRepository;
    private final MatchExplanationRepository matchExplanationRepository;
    private final MatchingAlgorithmVersionRepository algorithmVersionRepository;
    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final UserSkillRepository userSkillRepository;
    private final JobPreferenceRepository jobPreferenceRepository;
    private final PreferredRoleRepository preferredRoleRepository;
    private final PreferredLocationRepository preferredLocationRepository;
    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final ResumeRepository resumeRepository;
    private final ResumeParseResultRepository resumeParseResultRepository;
    private final JobRepository jobRepository;
    private final JobSkillRepository jobSkillRepository;
    private final JobLocationRepository jobLocationRepository;
    private final AiMatchingClient aiMatchingClient;
    private final MatchInputFingerprintService fingerprintService;
    private final MatchQualityEvaluator qualityEvaluator;
    private final AutoMatchingProperties autoMatchingProperties;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate readTx;
    private final TransactionTemplate writeTx;

    @Autowired
    public JobMatchingService(
            JobMatchRepository jobMatchRepository,
            MatchExplanationRepository matchExplanationRepository,
            MatchingAlgorithmVersionRepository algorithmVersionRepository,
            UserRepository userRepository,
            UserProfileRepository userProfileRepository,
            UserSkillRepository userSkillRepository,
            JobPreferenceRepository jobPreferenceRepository,
            PreferredRoleRepository preferredRoleRepository,
            PreferredLocationRepository preferredLocationRepository,
            NotificationPreferenceRepository notificationPreferenceRepository,
            ResumeRepository resumeRepository,
            ResumeParseResultRepository resumeParseResultRepository,
            JobRepository jobRepository,
            JobSkillRepository jobSkillRepository,
            JobLocationRepository jobLocationRepository,
            AiMatchingClient aiMatchingClient,
            MatchInputFingerprintService fingerprintService,
            MatchQualityEvaluator qualityEvaluator,
            AutoMatchingProperties autoMatchingProperties,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager
    ) {
        this.jobMatchRepository = jobMatchRepository;
        this.matchExplanationRepository = matchExplanationRepository;
        this.algorithmVersionRepository = algorithmVersionRepository;
        this.userRepository = userRepository;
        this.userProfileRepository = userProfileRepository;
        this.userSkillRepository = userSkillRepository;
        this.jobPreferenceRepository = jobPreferenceRepository;
        this.preferredRoleRepository = preferredRoleRepository;
        this.preferredLocationRepository = preferredLocationRepository;
        this.notificationPreferenceRepository = notificationPreferenceRepository;
        this.resumeRepository = resumeRepository;
        this.resumeParseResultRepository = resumeParseResultRepository;
        this.jobRepository = jobRepository;
        this.jobSkillRepository = jobSkillRepository;
        this.jobLocationRepository = jobLocationRepository;
        this.aiMatchingClient = aiMatchingClient;
        this.fingerprintService = fingerprintService;
        this.qualityEvaluator = qualityEvaluator;
        this.autoMatchingProperties = autoMatchingProperties;
        this.objectMapper = objectMapper;
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
        this.writeTx = new TransactionTemplate(transactionManager);
    }

    public JobMatchResponse scoreJobForUser(UUID userId, UUID jobId, UUID requestedResumeId) {
        PreparedMatchInput prepared = readTx.execute(status -> prepareMatchInput(userId, jobId, requestedResumeId));
        if (prepared == null) {
            throw new IllegalStateException("Failed to prepare match input.");
        }

        // Execute external AI HTTP call outside any database transaction to avoid holding connections across I/O.
        AiMatchResult aiResult = aiMatchingClient.scoreMatch(prepared.aiRequest());
        if (!aiResult.succeeded()) {
            log.warn("AI matching failed jobId={} errorCode={}", jobId, aiResult.errorCode());
            throw new BusinessValidationException(aiResult.errorCode() + ": " + aiResult.errorSummary());
        }

        try {
            return writeTx.execute(status -> persistMatchResult(userId, jobId, prepared, aiResult.payload(), false));
        } catch (DataIntegrityViolationException ex) {
            log.warn("Concurrent match creation conflict userId={} jobId={}", userId, jobId);
            throw new ResourceConflictException(
                    "A concurrent match request is already being processed for this job. Please retry."
            );
        }
    }

    /**
     * Side-effect-free job-specific resume analysis.
     * Calls the real matching engine using the exact requested resume (or primary fallback)
     * without persisting job_matches, flipping is_latest, mutating primary resume,
     * marking matches stale, or triggering notifications.
     */
    public JobMatchAnalysisResponse analyzeJobWithResume(UUID userId, UUID jobId, UUID requestedResumeId) {
        record PreviewMeta(
                PreparedMatchInput prepared,
                String jobTitle,
                String companyName,
                String jobStatus,
                String formattedLocation,
                String workMode,
                String employmentType,
                UUID resumeId,
                String resumeDisplayName,
                Integer resumeVersionNumber,
                boolean resumePrimary,
                String resumeParseStatus,
                UUID resumeParseResultId
        ) {
        }

        PreviewMeta meta = readTx.execute(status -> {
            PreparedMatchInput prepared = prepareMatchInput(userId, jobId, requestedResumeId);
            Job job = jobRepository.findById(jobId)
                    .filter(j -> j.getStatus() == JobStatus.ACTIVE)
                    .orElseThrow(() -> new ResourceNotFoundException("Active job not found."));
            Resume resume = resolveResumeForUser(userId, requestedResumeId);
            ResumeParseResult pr = resolveParsedResult(resume);
            return new PreviewMeta(
                    prepared,
                    job.getTitle(),
                    job.getCompany().getName(),
                    job.getStatus().name(),
                    formatJobLocation(job.getId()),
                    job.getWorkMode() != null ? job.getWorkMode().name() : null,
                    job.getEmploymentType() != null ? job.getEmploymentType().name() : null,
                    resume != null ? resume.getId() : null,
                    resume != null ? (resume.getDisplayName() != null && !resume.getDisplayName().isBlank()
                            ? resume.getDisplayName() : resume.getFileName()) : null,
                    resume != null ? resume.getVersionNumber() : null,
                    resume != null && resume.isPrimary(),
                    resume != null && resume.getParseStatus() != null ? resume.getParseStatus().name() : "NOT_PARSED",
                    pr != null ? pr.getId() : null
            );
        });

        if (meta == null) {
            throw new IllegalStateException("Failed to prepare match analysis.");
        }

        // External AI HTTP call strictly outside any DB transaction.
        AiMatchResult aiResult = aiMatchingClient.scoreMatch(meta.prepared().aiRequest());
        if (!aiResult.succeeded()) {
            log.warn("AI side-effect-free analysis failed jobId={} errorCode={}", jobId, aiResult.errorCode());
            throw new BusinessValidationException(aiResult.errorCode() + ": " + aiResult.errorSummary());
        }

        AiMatchScorePayload payload = aiResult.payload();
        return new JobMatchAnalysisResponse(
                true,
                jobId,
                meta.jobTitle(),
                meta.companyName(),
                meta.jobStatus(),
                meta.formattedLocation(),
                meta.workMode(),
                meta.employmentType(),
                meta.resumeId(),
                meta.resumeDisplayName(),
                meta.resumeVersionNumber(),
                meta.resumePrimary(),
                meta.resumeParseStatus(),
                meta.resumeParseResultId(),
                payload.algorithmVersion(),
                payload.matchScore(),
                payload.skillMatchScore(),
                payload.roleRelevanceScore(),
                payload.dataCompletenessScore(),
                payload.confidenceLevel(),
                payload.experienceFit(),
                payload.locationFit(),
                payload.workModeFit(),
                payload.graduationFit(),
                payload.skills(),
                payload.factors(),
                payload.unknownData(),
                meta.prepared().skillSources(),
                new MatchExplanationDto(
                        payload.summary(),
                        payload.matchedSkillsSummary(),
                        payload.missingSkillsSummary(),
                        payload.eligibilityNotes()
                ),
                Instant.now()
        );
    }

    /**
     * Prepares a read-only matching input snapshot with deterministic input fingerprint.
     * Reused by both manual and automatic matching engines.
     */
    public PreparedMatchInput prepareMatchSnapshot(UUID userId, UUID jobId, UUID requestedResumeId) {
        return readTx.execute(status -> prepareMatchInput(userId, jobId, requestedResumeId));
    }

    /**
     * Persists an AI match result only if the underlying job is still active/unexpired and
     * the input fingerprint has not changed since {@code prepared} was captured.
     * Returns empty if the result is obsolete (superseded) and was safely discarded.
     */
    public Optional<JobMatchResponse> persistIfFresh(
            UUID userId,
            UUID jobId,
            PreparedMatchInput prepared,
            AiMatchScorePayload payload
    ) {
        JobMatchResponse saved = writeTx.execute(status ->
                persistMatchResult(userId, jobId, prepared, payload, true));
        return Optional.ofNullable(saved);
    }

    private PreparedMatchInput prepareMatchInput(UUID userId, UUID jobId, UUID requestedResumeId) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User not found.");
        }

        Job job = jobRepository.findById(jobId)
                .filter(j -> j.getStatus() == JobStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Active job not found."));

        Resume resume = resolveResumeForUser(userId, requestedResumeId);
        ResumeParseResult parseResult = resolveParsedResult(resume);

        List<String> skillSources = new ArrayList<>();
        Set<String> candidateSkills = new LinkedHashSet<>();
        Integer totalExpMonths = null;
        String expDurationStatus = "UNKNOWN";
        String resumeConfidence = "UNKNOWN";
        boolean hasParsedResume = false;
        String parseRev = "";

        if (parseResult != null && parseResult.getParseStatus() == ResumeParseStatus.PARSED) {
            hasParsedResume = true;
            resumeConfidence = nonBlankOrDefault(parseResult.getOverallConfidence(), "UNKNOWN");
            totalExpMonths = parseResult.getTotalExperienceMonths();
            expDurationStatus = nonBlankOrDefault(parseResult.getExperienceDurationStatus(), "UNKNOWN");
            parseRev = (parseResult.getParserVersion() != null ? parseResult.getParserVersion() : "")
                    + "@" + (parseResult.getParsedAt() != null ? parseResult.getParsedAt().toString() : "");
            ParsedResumeDataDto parsed = readJson(parseResult.getParsedPayloadJson(), ParsedResumeDataDto.class);
            if (parsed != null && parsed.skills() != null) {
                int before = candidateSkills.size();
                for (ParsedSkillDto s : parsed.skills()) {
                    if (s.normalizedName() != null && !s.normalizedName().isBlank()) {
                        candidateSkills.add(s.normalizedName().trim());
                    } else if (s.name() != null && !s.name().isBlank()) {
                        candidateSkills.add(s.name().trim());
                    }
                }
                if (candidateSkills.size() > before) {
                    skillSources.add("PARSED_RESUME");
                }
            }
        }

        List<UserSkill> profileSkills = userSkillRepository.findByUserId(userId);
        if (!profileSkills.isEmpty()) {
            int before = candidateSkills.size();
            for (UserSkill us : profileSkills) {
                if (us.getSkill() != null && us.getSkill().getName() != null && !us.getSkill().getName().isBlank()) {
                    candidateSkills.add(us.getSkill().getName().trim());
                }
            }
            if (candidateSkills.size() > before || !skillSources.contains("PROFILE_SKILLS")) {
                skillSources.add("PROFILE_SKILLS");
            }
        }

        UserProfile profile = userProfileRepository.findByUserId(userId).orElse(null);
        Integer graduationYear = profile != null && profile.getGraduationYear() != null
                ? profile.getGraduationYear().intValue() : null;

        JobPreference pref = jobPreferenceRepository.findByUserId(userId).orElse(null);
        String remotePreference = pref != null && pref.getRemotePreference() != null
                ? pref.getRemotePreference().name() : null;

        List<String> preferredRoles = preferredRoleRepository.findByUserIdOrderByPriorityRankAsc(userId).stream()
                .map(PreferredRole::getRoleCategory)
                .filter(rc -> rc != null)
                .map(Enum::name)
                .distinct()
                .sorted()
                .toList();

        List<String> preferredLocations = preferredLocationRepository.findByUserId(userId).stream()
                .map(PreferredLocation::getCity)
                .filter(c -> c != null && !c.isBlank())
                .map(String::trim)
                .distinct()
                .sorted()
                .toList();

        List<JobSkill> jobSkills = jobSkillRepository.findByJobId(jobId);
        List<String> requiredSkills = new ArrayList<>();
        List<String> preferredJobSkills = new ArrayList<>();
        for (JobSkill js : jobSkills) {
            String name = js.getSkill() != null ? js.getSkill().getName() : null;
            if (name == null || name.isBlank()) {
                continue;
            }
            if (js.getRequirementType() == SkillRequirementType.REQUIRED) {
                requiredSkills.add(name.trim());
            } else {
                preferredJobSkills.add(name.trim());
            }
        }

        List<AiMatchLocationInput> locations = jobLocationRepository.findByJobId(jobId).stream()
                .map(this::toLocationInput)
                .toList();

        AiMatchScoreRequest aiRequest = new AiMatchScoreRequest(
                new AiMatchCandidateInput(
                        new ArrayList<>(candidateSkills),
                        totalExpMonths,
                        expDurationStatus,
                        resumeConfidence,
                        graduationYear,
                        preferredRoles,
                        preferredLocations,
                        remotePreference,
                        hasParsedResume
                ),
                new AiMatchJobInput(
                        job.getTitle(),
                        job.getRoleCategory() != null ? job.getRoleCategory().name() : null,
                        requiredSkills,
                        preferredJobSkills,
                        job.getExperienceMinYears() != null ? job.getExperienceMinYears().doubleValue() : null,
                        job.getExperienceMaxYears() != null ? job.getExperienceMaxYears().doubleValue() : null,
                        job.getGraduationYearMin() != null ? job.getGraduationYearMin().intValue() : null,
                        job.getGraduationYearMax() != null ? job.getGraduationYearMax().intValue() : null,
                        job.getWorkMode() != null ? job.getWorkMode().name() : null,
                        locations
                )
        );

        String configuredAlgo = nonBlankOrDefault(autoMatchingProperties.getAlgorithmVersion(), DEFAULT_ALGO_VERSION);
        UUID resumeId = resume != null ? resume.getId() : null;
        UUID parseResultId = parseResult != null ? parseResult.getId() : null;
        String fingerprint = fingerprintService.computeFingerprint(
                userId, jobId, resumeId, parseResultId, parseRev, configuredAlgo, aiRequest
        );

        Integer userMinScore = resolveUserMinMatchScore(userId, pref);

        return new PreparedMatchInput(
                aiRequest,
                resumeId,
                parseResultId,
                skillSources,
                fingerprint,
                hasParsedResume,
                userMinScore
        );
    }

    private Integer resolveUserMinMatchScore(UUID userId, JobPreference pref) {
        NotificationPreference notifPref = notificationPreferenceRepository.findByUserId(userId).orElse(null);
        if (pref != null && pref.getMinMatchScore() != null) {
            return pref.getMinMatchScore().intValue();
        }
        if (notifPref != null && notifPref.getMinMatchScore() != null) {
            return notifPref.getMinMatchScore().intValue();
        }
        return null;
    }

    private JobMatchResponse persistMatchResult(
            UUID userId,
            UUID jobId,
            PreparedMatchInput prepared,
            AiMatchScorePayload payload,
            boolean revalidateFingerprint
    ) {
        Instant now = Instant.now();
        Job job = jobRepository.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.ACTIVE || job.isEligibleForExpiration(now)) {
            if (revalidateFingerprint) {
                log.info("Discarding obsolete match result because job is inactive or expired jobId={}", jobId);
                return null;
            }
            throw new ResourceNotFoundException("Active job not found.");
        }

        if (revalidateFingerprint) {
            PreparedMatchInput current = prepareMatchInput(userId, jobId, null);
            if (!prepared.inputFingerprint().equals(current.inputFingerprint())) {
                log.info("Discarding obsolete match result because inputs changed during AI call jobId={}", jobId);
                return null;
            }
        }

        User user = userRepository.getReferenceById(userId);
        Resume resume = prepared.resumeId() != null ? resumeRepository.findById(prepared.resumeId()).orElse(null) : null;
        ResumeParseResult parseResult = prepared.resumeParseResultId() != null
                ? resumeParseResultRepository.findById(prepared.resumeParseResultId()).orElse(null) : null;

        MatchingAlgorithmVersion algoVersion = resolveAlgorithmVersion(payload.algorithmVersion());

        // Preserve history: mark previous latest row as non-latest before inserting the new snapshot.
        Optional<JobMatch> existingLatest = jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(userId, jobId);
        if (existingLatest.isPresent()) {
            JobMatch prev = existingLatest.get();
            prev.setLatest(false);
            jobMatchRepository.saveAndFlush(prev);
        }

        JobMatch match = new JobMatch();
        match.setUser(user);
        match.setJob(job);
        match.setAlgorithmVersion(algoVersion);
        match.setResume(resume);
        match.setResumeParseResult(parseResult);
        match.setMatchScore(scaleScore(payload.matchScore()));
        match.setSkillMatchScore(scaleScore(payload.skillMatchScore()));
        match.setRoleRelevanceScore(scaleScore(payload.roleRelevanceScore()));
        match.setDataCompletenessScore(scaleScore(payload.dataCompletenessScore()));
        match.setConfidenceLevel(nonBlankOrDefault(payload.confidenceLevel(), "LOW"));
        match.setLocationCompatible("MATCHED".equalsIgnoreCase(payload.locationFit()));
        match.setGraduationEligible("MATCHED".equalsIgnoreCase(payload.graduationFit()));
        match.setExperienceCompatible("MATCHED".equalsIgnoreCase(payload.experienceFit()));
        match.setLatest(true);
        match.setStale(false);
        match.setGeneratedAt(now);
        match.setInputFingerprint(prepared.inputFingerprint());

        QualificationResult qualification = qualityEvaluator.evaluate(
                match,
                job,
                nonBlankOrDefault(payload.experienceFit(), "UNKNOWN"),
                nonBlankOrDefault(payload.locationFit(), "UNKNOWN"),
                nonBlankOrDefault(payload.workModeFit(), "UNKNOWN"),
                payload.factors() != null ? payload.factors() : List.of(),
                payload.unknownData() != null ? payload.unknownData() : List.of(),
                prepared.userMinScoreOverride(),
                now
        );
        match.setQualificationStatus(qualification.status());
        match.setQualificationReason(truncate(qualification.reason(), 500));

        match = jobMatchRepository.saveAndFlush(match);

        MatchDetailsPayload details = new MatchDetailsPayload(
                nonBlankOrDefault(payload.experienceFit(), "UNKNOWN"),
                nonBlankOrDefault(payload.locationFit(), "UNKNOWN"),
                nonBlankOrDefault(payload.workModeFit(), "UNKNOWN"),
                nonBlankOrDefault(payload.graduationFit(), "UNKNOWN"),
                payload.skills() != null ? payload.skills()
                        : new SkillComparisonDto(List.of(), List.of(), List.of(), List.of()),
                payload.factors() != null ? payload.factors() : List.of(),
                payload.unknownData() != null ? payload.unknownData() : List.of(),
                prepared.skillSources()
        );

        MatchExplanation explanation = new MatchExplanation();
        explanation.setJobMatch(match);
        explanation.setSummary(nonBlankOrDefault(payload.summary(), "Match explanation unavailable."));
        explanation.setMatchedSkillsSummary(payload.matchedSkillsSummary());
        explanation.setMissingSkillsSummary(payload.missingSkillsSummary());
        explanation.setEligibilityNotes(payload.eligibilityNotes());
        explanation.setDetailsJson(writeJson(details));
        explanation = matchExplanationRepository.save(explanation);

        log.info("Match computed matchId={} jobId={} algo={} score={} confidence={} qualification={}",
                match.getId(), jobId, algoVersion.getVersionCode(), match.getMatchScore(),
                match.getConfidenceLevel(), match.getQualificationStatus());
        return toResponse(match, explanation, details);
    }

    public record PreparedMatchInput(
            AiMatchScoreRequest aiRequest,
            UUID resumeId,
            UUID resumeParseResultId,
            List<String> skillSources,
            String inputFingerprint,
            boolean hasParsedResume,
            Integer userMinScoreOverride
    ) {
    }

    @Transactional(readOnly = true)
    public Page<JobMatchResponse> listLatestMatches(UUID userId, BigDecimal minScore, Pageable pageable) {
        return listLatestMatches(userId, minScore, false, pageable);
    }

    @Transactional(readOnly = true)
    public Page<JobMatchResponse> listLatestMatches(UUID userId, BigDecimal minScore, boolean qualifiedOnly, Pageable pageable) {
        return listLatestMatches(userId, null, null, null, null, null, minScore, qualifiedOnly, false, false, null, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<JobMatchResponse> listLatestMatches(
            UUID userId,
            String query,
            String location,
            WorkMode workMode,
            JobEmploymentType employmentType,
            String confidenceLevel,
            BigDecimal minScore,
            boolean qualifiedOnly,
            boolean savedOnly,
            Instant postedAfter,
            String sortBy,
            Pageable pageable
    ) {
        return listLatestMatches(userId, query, location, workMode, employmentType, confidenceLevel,
                minScore, qualifiedOnly, false, savedOnly, postedAfter, sortBy, pageable);
    }

    @Transactional(readOnly = true)
    public Page<JobMatchResponse> listLatestMatches(
            UUID userId,
            String query,
            String location,
            WorkMode workMode,
            JobEmploymentType employmentType,
            String confidenceLevel,
            BigDecimal minScore,
            boolean qualifiedOnly,
            boolean belowThresholdOnly,
            boolean savedOnly,
            Instant postedAfter,
            String sortBy,
            Pageable pageable
    ) {
        Sort sort = resolveMatchSort(sortBy);
        int pageSize = Math.min(Math.max(1, pageable.getPageSize()), 100);
        Pageable effectivePageable = PageRequest.of(Math.max(0, pageable.getPageNumber()), pageSize, sort);

        Specification<JobMatch> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("user").get("id"), userId));
            predicates.add(cb.isTrue(root.get("latest")));

            if (qualifiedOnly) {
                predicates.add(cb.isFalse(root.get("stale")));
                predicates.add(cb.equal(root.get("qualificationStatus"), MatchQualificationStatus.QUALIFIED));
                predicates.add(cb.equal(root.get("job").get("status"), JobStatus.ACTIVE));
            } else if (belowThresholdOnly) {
                predicates.add(cb.isFalse(root.get("stale")));
                predicates.add(cb.equal(root.get("qualificationStatus"), MatchQualificationStatus.BELOW_THRESHOLD));
                predicates.add(cb.equal(root.get("job").get("status"), JobStatus.ACTIVE));
            }
            if (minScore != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("matchScore"), minScore));
            }
            if (confidenceLevel != null && !confidenceLevel.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("confidenceLevel")), confidenceLevel.trim().toUpperCase(java.util.Locale.ROOT)));
            }
            if (workMode != null) {
                predicates.add(cb.equal(root.get("job").get("workMode"), workMode));
            }
            if (employmentType != null) {
                predicates.add(cb.equal(root.get("job").get("employmentType"), employmentType));
            }
            if (postedAfter != null) {
                predicates.add(cb.greaterThanOrEqualTo(
                        cb.coalesce(root.get("job").get("postedAt"), root.get("job").get("firstSeenAt")),
                        postedAfter
                ));
            }
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(java.util.Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("job").get("title")), pattern),
                        cb.like(cb.lower(root.get("job").get("company").get("name")), pattern)
                ));
            }
            if (location != null && !location.isBlank()) {
                String locPattern = "%" + location.trim().toLowerCase(java.util.Locale.ROOT) + "%";
                Subquery<UUID> locSub = cq.subquery(UUID.class);
                Root<JobLocation> locRoot = locSub.from(JobLocation.class);
                locSub.select(locRoot.get("job").get("id"))
                        .where(cb.or(
                                cb.like(cb.lower(cb.coalesce(locRoot.get("city"), "")), locPattern),
                                cb.like(cb.lower(cb.coalesce(locRoot.get("state"), "")), locPattern),
                                cb.like(cb.lower(cb.coalesce(locRoot.get("rawLocationText"), "")), locPattern)
                        ));
                predicates.add(root.get("job").get("id").in(locSub));
            }
            if (savedOnly) {
                Subquery<UUID> savedSub = cq.subquery(UUID.class);
                Root<SavedJob> savedRoot = savedSub.from(SavedJob.class);
                savedSub.select(savedRoot.get("job").get("id"))
                        .where(cb.equal(savedRoot.get("user").get("id"), userId));
                predicates.add(root.get("job").get("id").in(savedSub));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        return jobMatchRepository.findAll(spec, effectivePageable).map(this::toResponseWithExplanation);
    }

    private static Sort resolveMatchSort(String sortBy) {
        if (sortBy == null || sortBy.isBlank()) {
            return Sort.by(Sort.Order.desc("matchScore"), Sort.Order.desc("generatedAt"), Sort.Order.asc("id"));
        }
        return switch (sortBy.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "posted_desc", "newest" -> Sort.by(Sort.Order.desc("job.postedAt"), Sort.Order.desc("job.firstSeenAt"), Sort.Order.desc("matchScore"), Sort.Order.asc("id"));
            case "matched_desc", "recent" -> Sort.by(Sort.Order.desc("generatedAt"), Sort.Order.desc("matchScore"), Sort.Order.asc("id"));
            case "company_asc", "company" -> Sort.by(Sort.Order.asc("job.company.name"), Sort.Order.desc("matchScore"), Sort.Order.asc("id"));
            default -> Sort.by(Sort.Order.desc("matchScore"), Sort.Order.desc("generatedAt"), Sort.Order.asc("id"));
        };
    }

    @Transactional(readOnly = true)
    public JobMatchResponse getMatchById(UUID userId, UUID matchId) {
        JobMatch match = jobMatchRepository.findByIdAndUserId(matchId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found."));
        return toResponseWithExplanation(match);
    }

    @Transactional(readOnly = true)
    public JobMatchResponse getLatestMatchForJob(UUID userId, UUID jobId) {
        JobMatch match = jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(userId, jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Match not found for job."));
        return toResponseWithExplanation(match);
    }

    @Transactional(readOnly = true)
    public List<JobMatchResponse> getMatchHistoryForJob(UUID userId, UUID jobId) {
        return jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(userId, jobId).stream()
                .map(this::toResponseWithExplanation)
                .toList();
    }

    @Transactional
    public int markStaleForUser(UUID userId) {
        return jobMatchRepository.markLatestStaleByUserId(userId);
    }

    @Transactional
    public int markStaleForJob(UUID jobId) {
        return jobMatchRepository.markLatestStaleByJobId(jobId);
    }

    private Resume resolveResumeForUser(UUID userId, UUID requestedResumeId) {
        if (requestedResumeId != null) {
            return resumeRepository.findByIdAndUserId(requestedResumeId, userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Resume not found."));
        }
        Optional<Resume> primary = resumeRepository.findByUserIdAndPrimaryTrue(userId);
        if (primary.isPresent()) {
            return primary.get();
        }
        List<Resume> all = resumeRepository.findByUserIdOrderByUploadedAtDesc(userId);
        return all.isEmpty() ? null : all.get(0);
    }

    private ResumeParseResult resolveParsedResult(Resume resume) {
        if (resume == null) {
            return null;
        }
        return resumeParseResultRepository.findByResumeId(resume.getId()).orElse(null);
    }

    private MatchingAlgorithmVersion resolveAlgorithmVersion(String versionCodeRaw) {
        String versionCode = nonBlankOrDefault(versionCodeRaw, DEFAULT_ALGO_VERSION);
        return algorithmVersionRepository.findByVersionCode(versionCode)
                .orElseGet(() -> {
                    MatchingAlgorithmVersion v = new MatchingAlgorithmVersion();
                    v.setVersionCode(versionCode);
                    v.setDescription(DEFAULT_ALGO_DESCRIPTION);
                    v.setActive(true);
                    return algorithmVersionRepository.save(v);
                });
    }

    private AiMatchLocationInput toLocationInput(JobLocation loc) {
        return new AiMatchLocationInput(loc.getCity(), loc.getState(), loc.getCountryCode(), loc.isRemote());
    }

    private JobMatchResponse toResponseWithExplanation(JobMatch match) {
        MatchExplanation explanation = matchExplanationRepository.findByJobMatchId(match.getId()).orElse(null);
        MatchDetailsPayload details = explanation != null
                ? readJson(explanation.getDetailsJson(), MatchDetailsPayload.class)
                : null;
        return toResponse(match, explanation, details);
    }

    private JobMatchResponse toResponse(
            JobMatch match,
            MatchExplanation explanation,
            MatchDetailsPayload details
    ) {
        SkillComparisonDto skills = details != null && details.skills() != null
                ? details.skills()
                : new SkillComparisonDto(List.of(), List.of(), List.of(), List.of());
        MatchExplanationDto explDto = explanation != null
                ? new MatchExplanationDto(
                        explanation.getSummary(),
                        explanation.getMatchedSkillsSummary(),
                        explanation.getMissingSkillsSummary(),
                        explanation.getEligibilityNotes()
                )
                : null;
        Job job = match.getJob();
        String formattedLocation = formatJobLocation(job.getId());
        return new JobMatchResponse(
                match.getId(),
                job.getId(),
                job.getTitle(),
                job.getCompany().getName(),
                job.getStatus().name(),
                job.getCanonicalUrl(),
                formattedLocation,
                job.getWorkMode() != null ? job.getWorkMode().name() : null,
                job.getEmploymentType() != null ? job.getEmploymentType().name() : null,
                job.getExperienceMinYears(),
                job.getExperienceMaxYears(),
                job.getSalaryMin(),
                job.getSalaryMax(),
                job.getSalaryCurrency(),
                job.getPostedAt(),
                job.getFirstSeenAt(),
                match.getResume() != null ? match.getResume().getId() : null,
                match.getResumeParseResult() != null ? match.getResumeParseResult().getId() : null,
                match.getAlgorithmVersion().getVersionCode(),
                match.getMatchScore(),
                match.getSkillMatchScore(),
                match.getRoleRelevanceScore(),
                match.getDataCompletenessScore(),
                match.getConfidenceLevel(),
                match.isLocationCompatible(),
                match.isGraduationEligible(),
                match.isExperienceCompatible(),
                details != null ? details.experienceFit() : "UNKNOWN",
                details != null ? details.locationFit() : "UNKNOWN",
                details != null ? details.workModeFit() : "UNKNOWN",
                details != null ? details.graduationFit() : "UNKNOWN",
                match.isLatest(),
                match.isStale(),
                match.getGeneratedAt(),
                skills,
                details != null && details.factors() != null ? details.factors() : List.of(),
                details != null && details.unknownData() != null ? details.unknownData() : List.of(),
                details != null && details.candidateSkillSources() != null ? details.candidateSkillSources() : List.of(),
                explDto,
                match.getQualificationStatus() != null ? match.getQualificationStatus().name() : null,
                match.getQualificationReason()
        );
    }

    private String formatJobLocation(UUID jobId) {
        List<JobLocation> locs = jobLocationRepository.findByJobId(jobId);
        if (locs == null || locs.isEmpty()) {
            return null;
        }
        return locs.stream()
                .map(l -> l.isRemote() ? "Remote"
                        : (l.getCity() != null && !l.getCity().isBlank() ? l.getCity().trim()
                        : (l.getRawLocationText() != null ? l.getRawLocationText().trim() : "")))
                .filter(s -> !s.isBlank())
                .distinct()
                .limit(2)
                .reduce((a, b) -> a + ", " + b)
                .orElse(null);
    }

    private BigDecimal scaleScore(BigDecimal raw) {
        if (raw == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal clamped = raw.max(BigDecimal.ZERO).min(new BigDecimal("100"));
        return clamped.setScale(2, RoundingMode.HALF_UP);
    }

    private String writeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private <T> T readJson(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception ex) {
            return null;
        }
    }

    private String nonBlankOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }
}
