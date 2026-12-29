package com.placementpilot.backend.matching.service;

import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.service.JobQueryService;
import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceConflictException;
import com.placementpilot.backend.matching.client.AiMatchingClient;
import com.placementpilot.backend.matching.client.AiMatchingClient.AiMatchResult;
import com.placementpilot.backend.matching.config.AutoMatchingProperties;
import com.placementpilot.backend.matching.dto.MatchDtos.FindMyMatchesSummaryResponse;
import com.placementpilot.backend.matching.dto.MatchDtos.JobMatchResponse;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchReadinessResponse;
import com.placementpilot.backend.matching.entity.AutoMatchEvaluation;
import com.placementpilot.backend.matching.entity.AutoMatchEvaluationStatus;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.repository.AutoMatchEvaluationRepository;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.service.JobMatchingService.PreparedMatchInput;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.skill.entity.JobPreference;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.application.repository.SavedJobRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Automatic job matching engine connecting Task 1.8 eligibility filtering,
 * Task 1.9 parsed resumes, and Task 1.10 explainable AI matching with strict
 * idempotency, bounded batching, retry backoff, and stale-result protection.
 *
 * <p>External AI HTTP requests are always executed outside database transactions.</p>
 */
@Service
public class AutoMatchingService {

    private static final Logger log = LoggerFactory.getLogger(AutoMatchingService.class);

    private final AutoMatchingProperties properties;
    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final JobRepository jobRepository;
    private final JobQueryService jobQueryService;
    private final JobMatchRepository jobMatchRepository;
    private final AutoMatchEvaluationRepository evaluationRepository;
    private final JobMatchingService jobMatchingService;
    private final AiMatchingClient aiMatchingClient;
    private final TransactionTemplate writeTx;
    private final ConcurrentHashMap<UUID, AtomicBoolean> activeUserRuns = new ConcurrentHashMap<>();
    private ResumeRepository resumeRepository;
    private JobPreferenceRepository jobPreferenceRepository;
    private SavedJobRepository savedJobRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setReadinessDependencies(
            ResumeRepository resumeRepository,
            JobPreferenceRepository jobPreferenceRepository,
            SavedJobRepository savedJobRepository
    ) {
        this.resumeRepository = resumeRepository;
        this.jobPreferenceRepository = jobPreferenceRepository;
        this.savedJobRepository = savedJobRepository;
    }

    public AutoMatchingService(
            AutoMatchingProperties properties,
            UserRepository userRepository,
            UserProfileRepository userProfileRepository,
            JobRepository jobRepository,
            JobQueryService jobQueryService,
            JobMatchRepository jobMatchRepository,
            AutoMatchEvaluationRepository evaluationRepository,
            JobMatchingService jobMatchingService,
            AiMatchingClient aiMatchingClient,
            PlatformTransactionManager transactionManager
    ) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.userProfileRepository = userProfileRepository;
        this.jobRepository = jobRepository;
        this.jobQueryService = jobQueryService;
        this.jobMatchRepository = jobMatchRepository;
        this.evaluationRepository = evaluationRepository;
        this.jobMatchingService = jobMatchingService;
        this.aiMatchingClient = aiMatchingClient;
        this.writeTx = new TransactionTemplate(transactionManager);
    }

    /**
     * Recovers any evaluation records stuck in {@code PROCESSING} beyond the configured timeout
     * (e.g., after an application restart or crash).
     */
    public int recoverStaleProcessing() {
        Instant now = Instant.now();
        Instant staleBefore = now.minus(Duration.ofMinutes(Math.max(1, properties.getProcessingTimeoutMinutes())));
        Integer recovered = writeTx.execute(status -> evaluationRepository.recoverStaleProcessing(staleBefore, now));
        return recovered == null ? 0 : recovered;
    }

    /**
     * Executes one bounded automatic matching cycle across active candidates and their
     * eligible active jobs, plus due retries.
     */
    public AutoMatchingRunSummary runCycle() {
        long startNanos = System.nanoTime();
        int batchSize = Math.max(1, properties.getBatchSize());
        int maxWork = Math.max(1, properties.getMaxEvaluationsPerRun());

        Counters counters = new Counters();
        counters.staleProcessingRecovered = recoverStaleProcessing();

        Set<UUID> seenJobs = new HashSet<>();
        int totalWork = 0;

        // 1. Process due retries first so previously failed eligible records are never starved.
        Instant now = Instant.now();
        Page<AutoMatchEvaluation> dueRetries = evaluationRepository
                .findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                        AutoMatchEvaluationStatus.RETRY_SCHEDULED,
                        now,
                        PageRequest.of(0, Math.min(batchSize, maxWork))
                );
        for (AutoMatchEvaluation retry : dueRetries.getContent()) {
            if (totalWork >= maxWork) {
                break;
            }
            UUID userId = retry.getUser().getId();
            UUID jobId = retry.getJob().getId();
            seenJobs.add(jobId);
            Outcome outcome = evaluatePair(userId, jobId, counters);
            if (outcome.countedAsWork) {
                totalWork++;
            }
        }

        // 2. Scan active candidates in bounded pages.
        int userPageIdx = 0;
        while (totalWork < maxWork) {
            Page<User> users = userRepository.findByAccountStatusOrderByCreatedAtAsc(
                    AccountStatus.ACTIVE, PageRequest.of(userPageIdx, batchSize));
            if (users.isEmpty()) {
                break;
            }
            for (User user : users.getContent()) {
                if (totalWork >= maxWork) {
                    break;
                }
                UUID userId = user.getId();
                counters.candidatesEvaluated++;

                if (!userProfileRepository.existsByUserId(userId)) {
                    counters.ineligibleSkipped++;
                    continue;
                }

                // Reuse Task 1.8 eligibility filtering in bounded pages (no full Cartesian product).
                int jobPageIdx = 0;
                while (totalWork < maxWork) {
                    Page<UUID> eligibleJobIds = jobQueryService.findEligibleJobIds(
                            userId, PageRequest.of(jobPageIdx, batchSize));
                    if (eligibleJobIds.isEmpty()) {
                        break;
                    }
                    for (UUID jobId : eligibleJobIds.getContent()) {
                        if (totalWork >= maxWork) {
                            break;
                        }
                        seenJobs.add(jobId);
                        Outcome outcome = evaluatePair(userId, jobId, counters);
                        if (outcome.countedAsWork) {
                            totalWork++;
                        }
                    }
                    if (!eligibleJobIds.hasNext()) {
                        break;
                    }
                    jobPageIdx++;
                }
            }
            if (!users.hasNext()) {
                break;
            }
            userPageIdx++;
        }

        long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new AutoMatchingRunSummary(
                counters.candidatesEvaluated,
                seenJobs.size(),
                counters.eligibleCombinations,
                counters.matchesCalculated,
                counters.qualifiedMatches,
                counters.unchangedSkipped,
                counters.ineligibleSkipped,
                counters.staleReEvaluated,
                counters.failedEvaluations,
                counters.retriesScheduled,
                counters.obsoleteDiscarded,
                counters.staleProcessingRecovered,
                durationMs
        );
    }

    /**
     * Authoritative readiness snapshot for the authenticated candidate.
     * Never falls back to an arbitrary first resume when no primary resume exists.
     */
    public MatchReadinessResponse getReadinessForUser(UUID userId) {
        long activeJobs = jobRepository.countByStatus(JobStatus.ACTIVE);
        long eligibleJobs = activeJobs > 0
                ? jobQueryService.findEligibleJobIds(userId, PageRequest.of(0, 1)).getTotalElements()
                : 0;

        Resume primary = resumeRepository != null
                ? resumeRepository.findByUserIdAndPrimaryTrue(userId).orElse(null)
                : null;
        boolean hasPrimary = primary != null;
        String parseStatus = primary != null && primary.getParseStatus() != null
                ? primary.getParseStatus().name()
                : null;

        long evaluated = jobMatchRepository.countLatestActiveByUserId(userId);
        long qualified = jobMatchRepository.countActiveQualifiedLatestMatches(userId, MatchQualificationStatus.QUALIFIED);
        long belowThreshold = jobMatchRepository.countActiveLatestByUserIdAndStatus(userId, MatchQualificationStatus.BELOW_THRESHOLD);
        long stale = jobMatchRepository.countLatestStaleByUserId(userId);
        long saved = savedJobRepository != null ? savedJobRepository.countByUserId(userId) : 0;

        Integer minThreshold = null;
        if (jobPreferenceRepository != null) {
            JobPreference pref = jobPreferenceRepository.findByUserId(userId).orElse(null);
            if (pref != null && pref.getMinMatchScore() != null) {
                minThreshold = pref.getMinMatchScore().intValue();
            }
        }
        if (minThreshold == null) {
            minThreshold = properties.getDefaultMinMatchScore();
        }

        boolean aiConfigured = aiMatchingClient.isConfigured();
        boolean aiHealthy = aiConfigured && aiMatchingClient.isHealthy();
        boolean inProgress = isUserRunInProgress(userId);

        String state;
        if (inProgress) {
            state = "MATCHING_IN_PROGRESS";
        } else if (activeJobs == 0) {
            state = "NO_ACTIVE_JOBS";
        } else if (!hasPrimary) {
            state = "NO_PRIMARY_RESUME";
        } else if ("FAILED".equalsIgnoreCase(parseStatus)) {
            state = "RESUME_PARSING_FAILED";
        } else if (!"PARSED".equalsIgnoreCase(parseStatus)) {
            state = "RESUME_NOT_PARSED";
        } else if (!aiHealthy) {
            state = "AI_SERVICE_UNAVAILABLE";
        } else if (evaluated == 0) {
            state = "MATCHING_NOT_STARTED";
        } else if (qualified == 0 && belowThreshold > 0) {
            state = "BELOW_THRESHOLD";
        } else {
            state = "READY";
        }

        return new MatchReadinessResponse(
                state,
                activeJobs,
                eligibleJobs,
                hasPrimary,
                primary != null ? primary.getId() : null,
                primary != null ? (primary.getDisplayName() != null && !primary.getDisplayName().isBlank()
                        ? primary.getDisplayName() : primary.getFileName()) : null,
                parseStatus,
                evaluated,
                qualified,
                belowThreshold,
                stale,
                saved,
                aiConfigured,
                aiHealthy,
                inProgress,
                minThreshold
        );
    }

    public boolean isUserRunInProgress(UUID userId) {
        AtomicBoolean flag = activeUserRuns.get(userId);
        return flag != null && flag.get();
    }

    /**
     * User-triggered, bounded matching strictly for the authenticated candidate using
     * their actual PARSED primary resume. Prevents concurrent duplicate runs per user
     * and never dispatches notifications or emails.
     */
    public FindMyMatchesSummaryResponse runForUser(UUID userId) {
        AtomicBoolean guard = activeUserRuns.computeIfAbsent(userId, ignored -> new AtomicBoolean(false));
        if (!guard.compareAndSet(false, true)) {
            throw new ResourceConflictException("Matching is already in progress for your account. Please wait a moment.");
        }
        long startNanos = System.nanoTime();
        try {
            if (resumeRepository != null) {
                Resume primary = resumeRepository.findByUserIdAndPrimaryTrue(userId).orElse(null);
                if (primary == null) {
                    throw new BusinessValidationException("NO_PRIMARY_RESUME: Upload or select your primary resume before finding matches.");
                }
                if (primary.getParseStatus() == ResumeParseStatus.FAILED) {
                    throw new BusinessValidationException("RESUME_PARSING_FAILED: Your primary resume could not be analyzed. Retry parsing to continue.");
                }
                if (primary.getParseStatus() != ResumeParseStatus.PARSED) {
                    throw new BusinessValidationException("RESUME_NOT_PARSED: Parse your primary resume before finding matches.");
                }
            }

            if (!aiMatchingClient.isHealthy()) {
                throw new BusinessValidationException("AI_SERVICE_UNAVAILABLE: Resume matching is temporarily unavailable. Try again later.");
            }

            int batchSize = Math.max(1, properties.getBatchSize());
            int maxWork = Math.max(1, properties.getMaxEvaluationsPerRun());
            int evaluated = 0;
            int qualified = 0;
            int belowThreshold = 0;
            int ineligible = 0;
            int alreadyCurrent = 0;
            int failed = 0;
            int obsoleteDiscarded = 0;
            int pageIdx = 0;

            while (evaluated < maxWork) {
                Page<UUID> eligibleJobIds = jobQueryService.findEligibleJobIds(
                        userId, PageRequest.of(pageIdx, batchSize));
                if (eligibleJobIds.isEmpty()) {
                    break;
                }
                for (UUID jobId : eligibleJobIds.getContent()) {
                    if (evaluated >= maxWork) {
                        break;
                    }
                    Counters c = new Counters();
                    Outcome outcome = evaluatePair(userId, jobId, c);
                    switch (outcome) {
                        case CALCULATED -> {
                            evaluated++;
                            if (c.qualifiedMatches > 0) {
                                qualified++;
                            } else {
                                Optional<JobMatch> latest = jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(userId, jobId);
                                if (latest.isPresent() && latest.get().getQualificationStatus() == MatchQualificationStatus.BELOW_THRESHOLD) {
                                    belowThreshold++;
                                } else {
                                    ineligible++;
                                }
                            }
                        }
                        case SKIPPED_UNCHANGED -> alreadyCurrent++;
                        case SKIPPED_INELIGIBLE -> ineligible++;
                        case RETRY_SCHEDULED, FAILED -> failed++;
                        case OBSOLETE_DISCARDED -> obsoleteDiscarded++;
                    }
                }
                if (!eligibleJobIds.hasNext()) {
                    break;
                }
                pageIdx++;
            }

            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            log.info("Manual Find-My-Matches completed userId={} evaluated={} qualified={} belowThreshold={} ineligible={} alreadyCurrent={} failed={} obsolete={} durationMs={}",
                    userId, evaluated, qualified, belowThreshold, ineligible, alreadyCurrent, failed, obsoleteDiscarded, durationMs);
            return new FindMyMatchesSummaryResponse(
                    evaluated, qualified, belowThreshold, ineligible, alreadyCurrent, failed, obsoleteDiscarded, durationMs);
        } finally {
            guard.set(false);
        }
    }

    /**
     * Evaluates a single candidate-job pair with idempotency, retry classification,
     * and stale-result protection.
     */
    public Outcome evaluatePair(UUID userId, UUID jobId, Counters counters) {
        Instant now = Instant.now();

        User user = userRepository.findById(userId).orElse(null);
        if (user == null || user.getAccountStatus() != AccountStatus.ACTIVE) {
            counters.ineligibleSkipped++;
            return Outcome.SKIPPED_INELIGIBLE;
        }

        Job job = jobRepository.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.ACTIVE || job.isEligibleForExpiration(now)) {
            counters.ineligibleSkipped++;
            return Outcome.SKIPPED_INELIGIBLE;
        }

        PreparedMatchInput prepared = jobMatchingService.prepareMatchSnapshot(userId, jobId, null);
        if (prepared == null) {
            counters.ineligibleSkipped++;
            return Outcome.SKIPPED_INELIGIBLE;
        }

        // Candidate eligibility for resume-based automatic matching: parsed resume required.
        if (prepared.resumeId() == null) {
            counters.ineligibleSkipped++;
            recordSkipped(userId, jobId, prepared.inputFingerprint(), "MISSING_RESUME", now);
            return Outcome.SKIPPED_INELIGIBLE;
        }
        if (!prepared.hasParsedResume()) {
            counters.ineligibleSkipped++;
            recordSkipped(userId, jobId, prepared.inputFingerprint(), "RESUME_NOT_PARSED", now);
            return Outcome.SKIPPED_INELIGIBLE;
        }

        counters.eligibleCombinations++;

        String fingerprint = prepared.inputFingerprint();

        // Check existing latest match for idempotency & stale status.
        Optional<JobMatch> existingLatest = jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(userId, jobId);
        boolean wasStale = existingLatest.isPresent() && existingLatest.get().isStale();
        if (existingLatest.isPresent()) {
            JobMatch latest = existingLatest.get();
            if (!latest.isStale() && fingerprint.equals(latest.getInputFingerprint())) {
                counters.unchangedSkipped++;
                return Outcome.SKIPPED_UNCHANGED;
            }
        }

        // Check existing evaluation state for backoff / max retries / active processing lock.
        Optional<AutoMatchEvaluation> existingEvalOpt = evaluationRepository.findByUserIdAndJobId(userId, jobId);
        if (existingEvalOpt.isPresent()) {
            AutoMatchEvaluation ev = existingEvalOpt.get();
            if (ev.getStatus() == AutoMatchEvaluationStatus.PROCESSING
                    && ev.getLockedAt() != null
                    && ev.getLockedAt().isAfter(now.minus(Duration.ofMinutes(Math.max(1, properties.getProcessingTimeoutMinutes()))))) {
                counters.unchangedSkipped++;
                return Outcome.SKIPPED_UNCHANGED;
            }
            if (fingerprint.equals(ev.getInputFingerprint())) {
                if (ev.getStatus() == AutoMatchEvaluationStatus.FAILED
                        && ev.getAttemptCount() >= ev.getMaxAttempts()) {
                    counters.unchangedSkipped++;
                    return Outcome.SKIPPED_UNCHANGED;
                }
                if (ev.getStatus() == AutoMatchEvaluationStatus.RETRY_SCHEDULED
                        && ev.getNextRetryAt() != null
                        && ev.getNextRetryAt().isAfter(now)) {
                    counters.unchangedSkipped++;
                    return Outcome.SKIPPED_UNCHANGED;
                }
            }
        }

        // Acquire PROCESSING lock in a short transaction.
        int attemptNumber = markProcessing(userId, jobId, fingerprint, now);

        // Execute external AI HTTP call outside any DB transaction.
        AiMatchResult aiResult;
        try {
            aiResult = aiMatchingClient.scoreMatch(prepared.aiRequest());
        } catch (Exception ex) {
            log.warn("Unexpected AI client exception jobId={}", jobId);
            aiResult = AiMatchResult.failure("AI_CLIENT_EXCEPTION", "Unexpected error calling AI matching service.", true);
        }

        Instant finishedAt = Instant.now();
        if (!aiResult.succeeded()) {
            if (aiResult.retryable() && attemptNumber < Math.max(1, properties.getMaxRetries())) {
                counters.retriesScheduled++;
                counters.failedEvaluations++;
                recordRetry(userId, jobId, fingerprint, attemptNumber, aiResult.errorCode(), aiResult.errorSummary(), finishedAt);
                return Outcome.RETRY_SCHEDULED;
            } else {
                counters.failedEvaluations++;
                recordFailure(userId, jobId, fingerprint, attemptNumber, aiResult.errorCode(), aiResult.errorSummary(), finishedAt);
                return Outcome.FAILED;
            }
        }

        // Persist only if inputs and job status are still valid (stale-result protection).
        try {
            Optional<JobMatchResponse> savedOpt = jobMatchingService.persistIfFresh(userId, jobId, prepared, aiResult.payload());
            if (savedOpt.isEmpty()) {
                counters.obsoleteDiscarded++;
                recordSuperseded(userId, jobId, fingerprint, finishedAt);
                return Outcome.OBSOLETE_DISCARDED;
            }

            JobMatchResponse saved = savedOpt.get();
            counters.matchesCalculated++;
            if (wasStale) {
                counters.staleReEvaluated++;
            }
            if (MatchQualificationStatus.QUALIFIED.name().equals(saved.qualificationStatus())) {
                counters.qualifiedMatches++;
            }
            recordCompleted(userId, jobId, fingerprint, saved.id(), finishedAt);
            return Outcome.CALCULATED;
        } catch (DataIntegrityViolationException conflict) {
            log.warn("Concurrent match insert conflict during auto-matching jobId={}", jobId);
            counters.obsoleteDiscarded++;
            recordSuperseded(userId, jobId, fingerprint, finishedAt);
            return Outcome.OBSOLETE_DISCARDED;
        } catch (Exception ex) {
            log.warn("Failed to persist auto-match result jobId={}", jobId);
            counters.failedEvaluations++;
            recordRetryOrFailure(userId, jobId, fingerprint, attemptNumber, "PERSISTENCE_ERROR",
                    "Failed to persist match result.", finishedAt, counters);
            return Outcome.FAILED;
        }
    }

    private int markProcessing(UUID userId, UUID jobId, String fingerprint, Instant now) {
        Integer attempt = writeTx.execute(status -> {
            AutoMatchEvaluation ev = getOrCreateEvaluation(userId, jobId, fingerprint);
            boolean fingerprintChanged = !fingerprint.equals(ev.getInputFingerprint());
            if (fingerprintChanged) {
                ev.setInputFingerprint(fingerprint);
                ev.setAttemptCount(0);
            }
            ev.setAttemptCount(ev.getAttemptCount() + 1);
            ev.setMaxAttempts(Math.max(1, properties.getMaxRetries()));
            ev.setStatus(AutoMatchEvaluationStatus.PROCESSING);
            ev.setLockedAt(now);
            ev.setNextRetryAt(null);
            ev.setSkipReason(null);
            evaluationRepository.save(ev);
            return ev.getAttemptCount();
        });
        return attempt == null ? 1 : attempt;
    }

    private void recordCompleted(UUID userId, UUID jobId, String fingerprint, UUID matchId, Instant now) {
        writeTx.executeWithoutResult(status -> {
            AutoMatchEvaluation ev = getOrCreateEvaluation(userId, jobId, fingerprint);
            ev.setInputFingerprint(fingerprint);
            ev.setStatus(AutoMatchEvaluationStatus.COMPLETED);
            ev.setLockedAt(null);
            ev.setNextRetryAt(null);
            ev.setLastErrorCode(null);
            ev.setLastErrorSummary(null);
            ev.setSkipReason(null);
            ev.setLastMatchId(matchId);
            ev.setLastEvaluatedAt(now);
            evaluationRepository.save(ev);
        });
    }

    private void recordSkipped(UUID userId, UUID jobId, String fingerprint, String reason, Instant now) {
        writeTx.executeWithoutResult(status -> {
            AutoMatchEvaluation ev = getOrCreateEvaluation(userId, jobId, fingerprint);
            ev.setInputFingerprint(fingerprint);
            ev.setStatus(AutoMatchEvaluationStatus.SKIPPED);
            ev.setLockedAt(null);
            ev.setNextRetryAt(null);
            ev.setSkipReason(truncate(reason, 120));
            ev.setLastEvaluatedAt(now);
            evaluationRepository.save(ev);
        });
    }

    private void recordSuperseded(UUID userId, UUID jobId, String fingerprint, Instant now) {
        writeTx.executeWithoutResult(status -> {
            AutoMatchEvaluation ev = getOrCreateEvaluation(userId, jobId, fingerprint);
            ev.setStatus(AutoMatchEvaluationStatus.SUPERSEDED);
            ev.setLockedAt(null);
            ev.setNextRetryAt(null);
            ev.setLastEvaluatedAt(now);
            evaluationRepository.save(ev);
        });
    }

    private void recordRetry(
            UUID userId,
            UUID jobId,
            String fingerprint,
            int attemptNumber,
            String errorCode,
            String errorSummary,
            Instant now
    ) {
        long baseSeconds = Math.max(1, properties.getRetryBaseDelaySeconds());
        long backoffSeconds = baseSeconds * (1L << Math.min(attemptNumber - 1, 6));
        Instant nextRetry = now.plusSeconds(backoffSeconds);
        writeTx.executeWithoutResult(status -> {
            AutoMatchEvaluation ev = getOrCreateEvaluation(userId, jobId, fingerprint);
            ev.setStatus(AutoMatchEvaluationStatus.RETRY_SCHEDULED);
            ev.setLockedAt(null);
            ev.setNextRetryAt(nextRetry);
            ev.setLastErrorCode(truncate(errorCode, 80));
            ev.setLastErrorSummary(truncate(errorSummary, 500));
            ev.setLastEvaluatedAt(now);
            evaluationRepository.save(ev);
        });
    }

    private void recordFailure(
            UUID userId,
            UUID jobId,
            String fingerprint,
            int attemptNumber,
            String errorCode,
            String errorSummary,
            Instant now
    ) {
        writeTx.executeWithoutResult(status -> {
            AutoMatchEvaluation ev = getOrCreateEvaluation(userId, jobId, fingerprint);
            ev.setStatus(AutoMatchEvaluationStatus.FAILED);
            ev.setAttemptCount(attemptNumber);
            ev.setLockedAt(null);
            ev.setNextRetryAt(null);
            ev.setLastErrorCode(truncate(errorCode, 80));
            ev.setLastErrorSummary(truncate(errorSummary, 500));
            ev.setLastEvaluatedAt(now);
            evaluationRepository.save(ev);
        });
    }

    private void recordRetryOrFailure(
            UUID userId,
            UUID jobId,
            String fingerprint,
            int attemptNumber,
            String errorCode,
            String errorSummary,
            Instant now,
            Counters counters
    ) {
        if (attemptNumber < Math.max(1, properties.getMaxRetries())) {
            counters.retriesScheduled++;
            recordRetry(userId, jobId, fingerprint, attemptNumber, errorCode, errorSummary, now);
        } else {
            recordFailure(userId, jobId, fingerprint, attemptNumber, errorCode, errorSummary, now);
        }
    }

    private AutoMatchEvaluation getOrCreateEvaluation(UUID userId, UUID jobId, String fingerprint) {
        return evaluationRepository.findByUserIdAndJobId(userId, jobId)
                .orElseGet(() -> {
                    AutoMatchEvaluation created = new AutoMatchEvaluation();
                    created.setUser(userRepository.getReferenceById(userId));
                    created.setJob(jobRepository.getReferenceById(jobId));
                    created.setInputFingerprint(fingerprint);
                    created.setMaxAttempts(Math.max(1, properties.getMaxRetries()));
                    return created;
                });
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }

    public static class Counters {
        int candidatesEvaluated;
        int eligibleCombinations;
        int matchesCalculated;
        int qualifiedMatches;
        int unchangedSkipped;
        int ineligibleSkipped;
        int staleReEvaluated;
        int failedEvaluations;
        int retriesScheduled;
        int obsoleteDiscarded;
        int staleProcessingRecovered;
    }

    public enum Outcome {
        CALCULATED(true),
        SKIPPED_UNCHANGED(false),
        SKIPPED_INELIGIBLE(false),
        RETRY_SCHEDULED(true),
        FAILED(true),
        OBSOLETE_DISCARDED(true);

        final boolean countedAsWork;

        Outcome(boolean countedAsWork) {
            this.countedAsWork = countedAsWork;
        }
    }
}
