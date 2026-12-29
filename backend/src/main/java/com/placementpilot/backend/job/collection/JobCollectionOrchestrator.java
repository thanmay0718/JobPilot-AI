package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceConflictException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.discovery.health.SourceHealthService;
import com.placementpilot.backend.job.collection.adapter.AdapterContext;
import com.placementpilot.backend.job.collection.adapter.AdapterRegistry;
import com.placementpilot.backend.job.collection.adapter.AdapterResult;
import com.placementpilot.backend.job.collection.adapter.JobSourceAdapter;
import com.placementpilot.backend.job.collection.scheduler.JobCollectionProperties;
import com.placementpilot.backend.job.entity.CollectionRunStatus;
import com.placementpilot.backend.job.entity.CollectionRunTrigger;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Coordinates provider collection runs with per-source overlap protection, bounded retries
 * with exponential backoff and jitter, rate limiting, and health tracking.
 * Network calls always execute outside database transactions.
 */
@Service
public class JobCollectionOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(JobCollectionOrchestrator.class);

    private final JobSourceRepository jobSourceRepository;
    private final AdapterRegistry adapterRegistry;
    private final ProviderRateLimiter rateLimiter;
    private final SourceHealthService sourceHealthService;
    private final JobCollectionService jobCollectionService;
    private final JobCollectionRunService runService;
    private final JobCollectionProperties properties;
    private final TransactionTemplate txTemplate;
    private final Set<UUID> activeSourceIds = ConcurrentHashMap.newKeySet();
    private final ExecutorService executor;

    @Autowired
    public JobCollectionOrchestrator(
            JobSourceRepository jobSourceRepository,
            AdapterRegistry adapterRegistry,
            ProviderRateLimiter rateLimiter,
            SourceHealthService sourceHealthService,
            JobCollectionService jobCollectionService,
            JobCollectionRunService runService,
            JobCollectionProperties properties,
            PlatformTransactionManager transactionManager
    ) {
        this(
                jobSourceRepository,
                adapterRegistry,
                rateLimiter,
                sourceHealthService,
                jobCollectionService,
                runService,
                properties,
                transactionManager,
                Executors.newFixedThreadPool(Math.max(1, properties.getWorkerPoolSize()), r -> {
                    Thread t = new Thread(r, "job-collection-worker");
                    t.setDaemon(true);
                    return t;
                })
        );
    }

    JobCollectionOrchestrator(
            JobSourceRepository jobSourceRepository,
            AdapterRegistry adapterRegistry,
            ProviderRateLimiter rateLimiter,
            SourceHealthService sourceHealthService,
            JobCollectionService jobCollectionService,
            JobCollectionRunService runService,
            JobCollectionProperties properties,
            PlatformTransactionManager transactionManager,
            ExecutorService executor
    ) {
        this.jobSourceRepository = jobSourceRepository;
        this.adapterRegistry = adapterRegistry;
        this.rateLimiter = rateLimiter;
        this.sourceHealthService = sourceHealthService;
        this.jobCollectionService = jobCollectionService;
        this.runService = runService;
        this.properties = properties;
        this.txTemplate = new TransactionTemplate(transactionManager);
        this.executor = executor;
    }

    /**
     * Triggers an asynchronous manual collection run for a single active source.
     * Returns immediately with the {@code RUNNING} {@link JobCollectionRun} record.
     */
    public JobCollectionRun triggerManualAsync(UUID sourceId) {
        SourceSnapshot snapshot = loadAndValidateForTrigger(sourceId, false);
        if (!activeSourceIds.add(sourceId)) {
            throw new ResourceConflictException("A collection run is already in progress for source " + sourceId);
        }
        JobCollectionRun run = null;
        try {
            run = runService.startRun(sourceId, CollectionRunTrigger.MANUAL, Instant.now());
            final UUID runId = run.getId();
            executor.submit(() -> executeAndRelease(snapshot, runId));
            return run;
        } catch (RuntimeException ex) {
            if (run != null) {
                tryMarkRunFailed(run.getId(), CollectionErrorCategories.ENQUEUE_FAILED,
                        "Failed to enqueue collection run: " + ex.getMessage());
            }
            activeSourceIds.remove(sourceId);
            throw ex;
        }
    }

    /**
     * Triggers asynchronous manual collection runs for all active, supported, non-running sources.
     */
    public List<JobCollectionRun> triggerAllManualAsync() {
        List<JobSource> activeSources = txTemplate.execute(status -> {
            List<JobSource> list = jobSourceRepository.findByActiveTrueOrderByDiscoveryPriorityAsc();
            list.forEach(s -> {
                if (s.getCompanySource() != null) {
                    s.getCompanySource().getAtsTenantIdentifier();
                }
            });
            return list;
        });
        List<JobCollectionRun> started = new ArrayList<>();
        if (activeSources == null) {
            return started;
        }
        for (JobSource source : activeSources) {
            if (!isSourceAllowedByRolloutPolicy(source) || adapterRegistry.forSource(source).isEmpty()) {
                continue;
            }
            if (!activeSourceIds.add(source.getId())) {
                continue;
            }
            JobCollectionRun run = null;
            try {
                SourceSnapshot snapshot = toSnapshot(source);
                run = runService.startRun(source.getId(), CollectionRunTrigger.MANUAL, Instant.now());
                final UUID runId = run.getId();
                executor.submit(() -> executeAndRelease(snapshot, runId));
                started.add(run);
            } catch (RuntimeException ex) {
                if (run != null) {
                    tryMarkRunFailed(run.getId(), CollectionErrorCategories.ENQUEUE_FAILED,
                            "Failed to enqueue collection run: " + ex.getMessage());
                }
                activeSourceIds.remove(source.getId());
                log.warn("Failed to enqueue manual collection for source={}: {}", source.getId(), ex.getMessage());
            }
        }
        return started;
    }

    /**
     * Executes a single collection run synchronously (used by scheduled cycles and tests).
     */
    public JobCollectionRun collectSourceSync(UUID sourceId, CollectionRunTrigger trigger) {
        SourceSnapshot snapshot = loadAndValidateForTrigger(sourceId, trigger == CollectionRunTrigger.SCHEDULED);
        if (!activeSourceIds.add(sourceId)) {
            throw new ResourceConflictException("A collection run is already in progress for source " + sourceId);
        }
        try {
            JobCollectionRun run = runService.startRun(sourceId, trigger, Instant.now());
            return executeRun(snapshot, run.getId());
        } finally {
            activeSourceIds.remove(sourceId);
        }
    }

    /**
     * Runs one scheduled discovery cycle across eligible sources in priority order.
     */
    public List<JobCollectionRun> runScheduledCycle(Instant now) {
        List<JobSource> activeSources = txTemplate.execute(status -> {
            List<JobSource> list = jobSourceRepository.findByActiveTrueOrderByDiscoveryPriorityAsc();
            list.forEach(s -> {
                if (s.getCompanySource() != null) {
                    s.getCompanySource().getAtsTenantIdentifier();
                }
            });
            return list;
        });
        List<JobCollectionRun> runs = new ArrayList<>();
        if (activeSources == null) {
            return runs;
        }
        for (JobSource source : activeSources) {
            if (!isSourceAllowedByRolloutPolicy(source)) {
                continue;
            }
            if (!properties.getAllowedPlatforms().contains(source.getAtsPlatform())) {
                continue;
            }
            Optional<JobSourceAdapter> optAdapter = adapterRegistry.forSource(source);
            if (optAdapter.isEmpty()) {
                continue;
            }
            String code = optAdapter.get().providerCode();
            if (isExplicitlyDisabled(code)) {
                continue;
            }
            if (!sourceHealthService.isEligibleForScheduling(source, now)) {
                continue;
            }
            if (!activeSourceIds.add(source.getId())) {
                continue;
            }
            try {
                SourceSnapshot snapshot = toSnapshot(source);
                JobCollectionRun run = runService.startRun(source.getId(), CollectionRunTrigger.SCHEDULED, now);
                runs.add(executeRun(snapshot, run.getId()));
            } catch (Exception ex) {
                log.warn("Scheduled collection error for source={}: {}", source.getId(), ex.getMessage());
            } finally {
                activeSourceIds.remove(source.getId());
            }
        }
        return runs;
    }

    public boolean isSourceRunning(UUID sourceId) {
        return activeSourceIds.contains(sourceId);
    }

    public boolean isSourceAllowedByRolloutPolicy(JobSource source) {
        return source != null && properties.allows(source.getSourceCode());
    }

    private void executeAndRelease(SourceSnapshot snapshot, UUID runId) {
        try {
            executeRun(snapshot, runId);
        } finally {
            activeSourceIds.remove(snapshot.jobSourceId());
        }
    }

    private JobCollectionRun executeRun(SourceSnapshot snapshot, UUID runId) {
        Instant startedAt = Instant.now();
        try {
            Optional<JobSourceAdapter> adapterOpt = adapterRegistry.forSource(snapshot.detachedSource());
            if (adapterOpt.isEmpty()) {
                String msg = "No adapter registered for platform " + snapshot.platform();
                recordFailureHealth(snapshot.jobSourceId(), null, CollectionErrorCategories.NO_ADAPTER, 0L, startedAt, msg);
                return runService.completeRun(
                        runId,
                        CollectionRunStatus.FAILED,
                        JobCollectionResult.empty(),
                        CollectionErrorCategories.NO_ADAPTER,
                        msg,
                        Instant.now()
                );
            }

            JobSourceAdapter adapter = adapterOpt.get();
            if (adapter.requiresCompanyTenant()
                    && (snapshot.tenantIdentifier() == null || snapshot.tenantIdentifier().isBlank())) {
                String msg = "Verified ATS tenant identifier is missing; source requires manual configuration.";
                recordFailureHealth(snapshot.jobSourceId(), null, CollectionErrorCategories.CONFIGURATION_MISSING, 0L, startedAt, msg);
                return runService.completeRun(
                        runId,
                        CollectionRunStatus.FAILED,
                        JobCollectionResult.empty(),
                        CollectionErrorCategories.CONFIGURATION_MISSING,
                        msg,
                        Instant.now()
                );
            }

            JobCollectionProperties.ProviderSettings providerSettings = properties.settingsFor(adapter.providerCode());
            boolean explicitlyConfigured = properties.getProviders() != null
                    && (properties.getProviders().containsKey(adapter.providerCode())
                        || properties.getProviders().containsKey(adapter.providerCode().toLowerCase(java.util.Locale.ROOT)));
            if (explicitlyConfigured && !providerSettings.isEnabled()) {
                String msg = "Provider " + adapter.providerCode() + " is disabled via configuration.";
                log.info("Skipping disabled provider runId={} sourceId={} provider={}",
                        runId, snapshot.jobSourceId(), adapter.providerCode());
                return runService.completeRun(
                        runId,
                        CollectionRunStatus.FAILED,
                        JobCollectionResult.empty(),
                        CollectionErrorCategories.CONFIGURATION_MISSING,
                        msg,
                        Instant.now()
                );
            }

            int effectiveMaxBytes = providerSettings.getMaxResponseBytes() > 0
                    ? Math.min(properties.getMaxResponseBytes(), providerSettings.getMaxResponseBytes())
                    : properties.getMaxResponseBytes();
            AdapterContext context = new AdapterContext(
                    snapshot.detachedSource(),
                    snapshot.tenantIdentifier() == null ? "" : snapshot.tenantIdentifier().trim(),
                    startedAt,
                    effectiveMaxBytes,
                    rateLimiter,
                    Math.max(1, providerSettings.getMaxPagesPerRun()),
                    Math.max(1, providerSettings.getMaxJobsPerRun())
            );

            AdapterResult result = executeWithRetries(adapter, context, runId, providerSettings, explicitlyConfigured);
            Instant completedAt = Instant.now();

            if (!result.success()) {
                recordFailureHealth(
                        snapshot.jobSourceId(),
                        result.httpStatus(),
                        result.errorCategory(),
                        result.durationMs(),
                        completedAt,
                        result.errorMessage()
                );
                log.warn("Collection run failed runId={} sourceId={} platform={} category={} status={}",
                        runId, snapshot.jobSourceId(), snapshot.platform(), result.errorCategory(), result.httpStatus());
                return runService.completeRun(
                        runId,
                        CollectionRunStatus.FAILED,
                        JobCollectionResult.empty(),
                        result.errorCategory(),
                        result.errorMessage(),
                        completedAt
                );
            }

            JobCollectionResult batchResult = jobCollectionService.processSuccessfulFetch(
                    snapshot.jobSourceId(),
                    snapshot.companySourceId(),
                    runId,
                    result.payloads(),
                    completedAt
            );
            recordSuccessHealth(snapshot.jobSourceId(), result.httpStatus(), result.durationMs(), completedAt);

            CollectionRunStatus finalStatus = batchResult.recordsFailed() > 0
                    ? CollectionRunStatus.PARTIAL
                    : CollectionRunStatus.COMPLETED;
            String errorCat = batchResult.recordsFailed() > 0 ? "ITEM_PROCESSING_PARTIAL" : null;
            String errorSum = batchResult.recordsFailed() > 0
                    ? batchResult.recordsFailed() + " item(s) failed normalization or persistence."
                    : null;

            log.info("Collection run finished runId={} sourceId={} status={} collected={} new={} updated={} failed={}",
                    runId, snapshot.jobSourceId(), finalStatus,
                    batchResult.recordsCollected(), batchResult.newJobs(),
                    batchResult.recordsUpdated(), batchResult.recordsFailed());

            return runService.completeRun(runId, finalStatus, batchResult, errorCat, errorSum, completedAt);
        } catch (RuntimeException ex) {
            Instant failedAt = Instant.now();
            long durationMs = Math.max(0L, Duration.between(startedAt, failedAt).toMillis());
            log.error("Unexpected runtime failure during collection runId={} sourceId={}: {}",
                    runId, snapshot.jobSourceId(), ex.getMessage(), ex);
            try {
                recordFailureHealth(snapshot.jobSourceId(), null, CollectionErrorCategories.UNEXPECTED_ERROR,
                        durationMs, failedAt, ex.getMessage());
            } catch (RuntimeException healthEx) {
                log.warn("Unable to record failure health for sourceId={}: {}",
                        snapshot.jobSourceId(), healthEx.getMessage());
            }
            return tryMarkRunFailed(runId, CollectionErrorCategories.UNEXPECTED_ERROR, ex.getMessage());
        }
    }

    private JobCollectionRun tryMarkRunFailed(UUID runId, String errorCategory, String errorSummary) {
        try {
            return runService.completeRun(
                    runId,
                    CollectionRunStatus.FAILED,
                    JobCollectionResult.empty(),
                    errorCategory,
                    errorSummary,
                    Instant.now()
            );
        } catch (RuntimeException dbEx) {
            log.warn("Unable to mark collection runId={} as FAILED ({}): {}",
                    runId, errorCategory, dbEx.getMessage());
            return null;
        }
    }

    private AdapterResult executeWithRetries(
            JobSourceAdapter adapter,
            AdapterContext context,
            UUID runId,
            JobCollectionProperties.ProviderSettings providerSettings,
            boolean explicitlyConfigured
    ) {
        int configuredRetries = explicitlyConfigured ? providerSettings.getMaxRetries() : properties.getMaxRetries();
        long configuredBaseDelay = explicitlyConfigured && providerSettings.getRetryBaseDelayMs() > 0
                ? providerSettings.getRetryBaseDelayMs()
                : properties.getRetryBaseDelayMs();
        int maxAttempts = Math.max(1, configuredRetries + 1);
        AdapterResult lastResult = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            lastResult = adapter.collect(context);
            if (lastResult.success()) {
                return lastResult;
            }
            if (!isRetryable(lastResult.errorCategory()) || attempt == maxAttempts) {
                return lastResult;
            }
            long backoffMs = computeBackoffWithJitterMs(attempt, configuredBaseDelay);
            log.debug("Retrying transient failure runId={} sourceId={} attempt={}/{} category={} delayMs={}",
                    runId, context.jobSource().getId(), attempt, maxAttempts, lastResult.errorCategory(), backoffMs);
            try {
                Thread.sleep(backoffMs);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return AdapterResult.failure(
                        CollectionErrorCategories.INTERRUPTED,
                        lastResult.httpStatus(),
                        lastResult.durationMs(),
                        "Retry sleep interrupted."
                );
            }
        }
        return lastResult;
    }

    private static boolean isRetryable(String errorCategory) {
        if (errorCategory == null) {
            return false;
        }
        return CollectionErrorCategories.TIMEOUT.equals(errorCategory)
                || CollectionErrorCategories.NETWORK_ERROR.equals(errorCategory)
                || errorCategory.startsWith("HTTP_5");
    }

    private long computeBackoffWithJitterMs(int attempt, long baseDelayMs) {
        long base = Math.max(10L, baseDelayMs);
        long exp = base * (1L << Math.min(attempt - 1, 5));
        long jitter = ThreadLocalRandom.current().nextLong(0, Math.max(1L, base / 2));
        return exp + jitter;
    }

    private boolean isExplicitlyDisabled(String providerCode) {
        if (properties.getProviders() == null || providerCode == null) {
            return false;
        }
        if (properties.getProviders().containsKey(providerCode)
                || properties.getProviders().containsKey(providerCode.toLowerCase(java.util.Locale.ROOT))) {
            return !properties.settingsFor(providerCode).isEnabled();
        }
        return false;
    }

    private SourceSnapshot loadAndValidateForTrigger(UUID sourceId, boolean enforceScheduleEligibility) {
        return txTemplate.execute(status -> {
            JobSource source = jobSourceRepository.findById(sourceId)
                    .orElseThrow(() -> new ResourceNotFoundException("JobSource not found: " + sourceId));
            if (!isSourceAllowedByRolloutPolicy(source)) {
                throw new BusinessValidationException("JobSource is outside the discovery allowlist");
            }
            if (!source.isActive()) {
                throw new BusinessValidationException("JobSource is disabled: " + sourceId);
            }
            Optional<JobSourceAdapter> adapterOpt = adapterRegistry.forSource(source);
            if (adapterOpt.isEmpty()) {
                throw new BusinessValidationException("Unsupported ATS platform for collection: " + source.getAtsPlatform());
            }
            if (isExplicitlyDisabled(adapterOpt.get().providerCode())) {
                throw new BusinessValidationException("Provider is disabled via configuration: " + adapterOpt.get().providerCode());
            }
            if (enforceScheduleEligibility && !sourceHealthService.isEligibleForScheduling(source, Instant.now())) {
                throw new BusinessValidationException("JobSource is in backoff window: " + sourceId);
            }
            return toSnapshot(source);
        });
    }

    private SourceSnapshot toSnapshot(JobSource source) {
        CompanySource cs = source.getCompanySource();
        UUID csId = cs != null ? cs.getId() : null;
        String tenantId = cs != null ? cs.getAtsTenantIdentifier() : null;
        if (properties.restricted() && !properties.matchesPilotTenant(
                source.getSourceCode(), source.getAtsPlatform(), tenantId)) {
            throw new BusinessValidationException("Source does not match the approved provider and tenant");
        }
        JobSource detached = new JobSource();
        detached.setId(source.getId());
        detached.setSourceCode(source.getSourceCode());
        detached.setSourceName(source.getSourceName());
        detached.setAtsPlatform(source.getAtsPlatform());
        detached.setActive(source.isActive());
        detached.setRateLimitPerMinute(source.getRateLimitPerMinute());
        detached.setCompanySource(cs);
        return new SourceSnapshot(
                source.getId(),
                csId,
                source.getAtsPlatform(),
                tenantId,
                source.getRateLimitPerMinute(),
                detached
        );
    }

    private void recordSuccessHealth(UUID jobSourceId, Integer httpStatus, long durationMs, Instant at) {
        txTemplate.executeWithoutResult(status -> jobSourceRepository.findById(jobSourceId).ifPresent(source -> {
            sourceHealthService.recordJobSourceSuccess(source, httpStatus, durationMs, at);
            jobSourceRepository.save(source);
        }));
    }

    private void recordFailureHealth(
            UUID jobSourceId,
            Integer httpStatus,
            String errorCategory,
            long durationMs,
            Instant at,
            String summary
    ) {
        txTemplate.executeWithoutResult(status -> jobSourceRepository.findById(jobSourceId).ifPresent(source -> {
            String message = errorCategory != null ? errorCategory + ": " + (summary == null ? "" : summary) : summary;
            sourceHealthService.recordJobSourceFailure(source, httpStatus, message, durationMs, at);
            jobSourceRepository.save(source);
        }));
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    private record SourceSnapshot(
            UUID jobSourceId,
            UUID companySourceId,
            AtsPlatform platform,
            String tenantIdentifier,
            int rateLimitPerMinute,
            JobSource detachedSource
    ) {
    }
}
