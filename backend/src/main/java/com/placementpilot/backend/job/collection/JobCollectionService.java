package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.job.collection.deduplication.DedupResolution;
import com.placementpilot.backend.job.collection.deduplication.JobDeduplicationService;
import com.placementpilot.backend.job.collection.deduplication.JobFingerprintService;
import com.placementpilot.backend.job.collection.deduplication.SourceAuthorityPolicy;
import com.placementpilot.backend.job.collection.ingestion.JobIngestionService;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import com.placementpilot.backend.job.collection.normalization.JobNormalizationService;
import com.placementpilot.backend.job.collection.normalization.JobSkillExtractorService;
import com.placementpilot.backend.job.collection.normalization.NormalizationException;
import com.placementpilot.backend.job.collection.scheduler.JobCollectionProperties;
import com.placementpilot.backend.job.collection.normalization.NormalizedJob;
import com.placementpilot.backend.job.collection.normalization.NormalizedLocation;
import com.placementpilot.backend.job.entity.DedupDecision;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobSkill;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobCollectionRunRepository;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSkillRepository;
import com.placementpilot.backend.job.repository.JobSourceRecordRepository;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.skill.entity.Skill;
import com.placementpilot.backend.skill.repository.SkillRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Persists normalized canonical jobs and raw source observations for a completed provider fetch.
 * Each item is processed in its own short {@code REQUIRES_NEW} transaction so no database
 * lock or transaction is ever held across external network calls and one malformed item
 * never rolls back valid observations.
 */
@Service
public class JobCollectionService {

    private static final Logger log = LoggerFactory.getLogger(JobCollectionService.class);

    private final JobNormalizationService normalizationService;
    private final JobFingerprintService fingerprintService;
    private final JobDeduplicationService deduplicationService;
    private final JobIngestionService ingestionService;
    private final JobRepository jobRepository;
    private final JobLocationRepository jobLocationRepository;
    private final JobSourceRecordRepository jobSourceRecordRepository;
    private final JobSourceRepository jobSourceRepository;
    private final JobCollectionRunRepository jobCollectionRunRepository;
    private final TransactionTemplate requiresNewTx;
    private JobMatchRepository jobMatchRepository;
    private final JobCollectionProperties properties;
    private SourceAuthorityPolicy sourceAuthorityPolicy = new SourceAuthorityPolicy();
    private JobSkillExtractorService skillExtractorService;
    private JobSkillRepository jobSkillRepository;
    private SkillRepository skillRepository;

    @Autowired(required = false)
    public void setJobMatchRepository(JobMatchRepository jobMatchRepository) {
        this.jobMatchRepository = jobMatchRepository;
    }

    @Autowired(required = false)
    public void setSourceAuthorityPolicy(SourceAuthorityPolicy sourceAuthorityPolicy) {
        if (sourceAuthorityPolicy != null) {
            this.sourceAuthorityPolicy = sourceAuthorityPolicy;
        }
    }

    @Autowired(required = false)
    public void setSkillExtractionDependencies(
            JobSkillExtractorService skillExtractorService,
            JobSkillRepository jobSkillRepository,
            SkillRepository skillRepository
    ) {
        this.skillExtractorService = skillExtractorService;
        this.jobSkillRepository = jobSkillRepository;
        this.skillRepository = skillRepository;
    }

    public JobCollectionService(
            JobNormalizationService normalizationService,
            JobFingerprintService fingerprintService,
            JobDeduplicationService deduplicationService,
            JobIngestionService ingestionService,
            JobRepository jobRepository,
            JobLocationRepository jobLocationRepository,
            JobSourceRecordRepository jobSourceRecordRepository,
            JobSourceRepository jobSourceRepository,
            JobCollectionRunRepository jobCollectionRunRepository,
            PlatformTransactionManager transactionManager,
            JobCollectionProperties properties
    ) {
        this.normalizationService = normalizationService;
        this.properties = properties;
        this.fingerprintService = fingerprintService;
        this.deduplicationService = deduplicationService;
        this.ingestionService = ingestionService;
        this.jobRepository = jobRepository;
        this.jobLocationRepository = jobLocationRepository;
        this.jobSourceRecordRepository = jobSourceRecordRepository;
        this.jobSourceRepository = jobSourceRepository;
        this.jobCollectionRunRepository = jobCollectionRunRepository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Processes all payloads from a complete, successful provider fetch.
     * Must only be called when the adapter fetch succeeded completely (never on partial/failed fetches).
     */
    public JobCollectionResult processSuccessfulFetch(
            UUID jobSourceId,
            UUID companySourceId,
            UUID runId,
            List<RawJobPayload> payloads,
            Instant collectedAt
    ) {
        int collected = payloads == null ? 0 : payloads.size();
        int created = 0;
        int updated = 0;
        int unchanged = 0;
        int failed = 0;
        int duplicatesFlagged = 0;
        int newJobs = 0;
        int repostedJobs = 0;

        if (payloads != null) {
            for (RawJobPayload payload : payloads) {
                ItemOutcome outcome = processSinglePayloadWithRetry(
                        jobSourceId, companySourceId, runId, payload, collectedAt);
                switch (outcome) {
                    case NEW_JOB -> {
                        created++;
                        newJobs++;
                    }
                    case DUPLICATE_FLAGGED -> {
                        created++;
                        newJobs++;
                        duplicatesFlagged++;
                    }
                    case REPOSTED -> {
                        updated++;
                        repostedJobs++;
                    }
                    case UPDATED -> updated++;
                    case UNCHANGED -> {
                        updated++; // Existing API counts all refreshed observations as updates.
                        unchanged++;
                    }
                    case FAILED -> failed++;
                }
            }
        }

        // A pilot snapshot cannot prove disappearance. Never reconcile a partial batch.
        int markedInactive = !properties.restricted() && failed == 0 && payloads != null
                ? markUnseenSourceRecordsInactive(jobSourceId, collectedAt) : 0;

        if (properties.restricted()) {
            log.info("Discovery run={} inserted={} changedOrRelinked={} unchanged={} failed={} flagged={}",
                    runId, created, updated - unchanged, unchanged, failed, duplicatesFlagged);
        }
        return new JobCollectionResult(
                collected,
                created,
                updated,
                failed,
                duplicatesFlagged,
                newJobs,
                repostedJobs,
                markedInactive
        );
    }

    private ItemOutcome processSinglePayloadWithRetry(
            UUID jobSourceId,
            UUID companySourceId,
            UUID runId,
            RawJobPayload payload,
            Instant collectedAt
    ) {
        try {
            return requiresNewTx.execute(status ->
                    processSinglePayload(jobSourceId, companySourceId, runId, payload, collectedAt));
        } catch (DataIntegrityViolationException concurrentEx) {
            // Concurrent collection run may have inserted the same canonical_url_hash or (source, external_id)
            log.debug("Retrying item after concurrent constraint conflict for source={} externalId={}",
                    jobSourceId, payload != null ? payload.externalJobId() : null);
            try {
                return requiresNewTx.execute(status ->
                        processSinglePayload(jobSourceId, companySourceId, runId, payload, collectedAt));
            } catch (Exception retryEx) {
                log.warn("Failed item after concurrent retry for source={} externalId={}: {}",
                        jobSourceId, payload != null ? payload.externalJobId() : null, retryEx.getMessage());
                return ItemOutcome.FAILED;
            }
        } catch (NormalizationException normEx) {
            log.debug("Skipping un-normalizable job payload for source={} externalId={}: {}",
                    jobSourceId, payload != null ? payload.externalJobId() : null, normEx.getMessage());
            return ItemOutcome.FAILED;
        } catch (Exception ex) {
            log.warn("Unexpected error processing job payload for source={} externalId={}: {}",
                    jobSourceId, payload != null ? payload.externalJobId() : null, ex.getMessage());
            return ItemOutcome.FAILED;
        }
    }

    private ItemOutcome processSinglePayload(
            UUID jobSourceId,
            UUID companySourceId,
            UUID runId,
            RawJobPayload payload,
            Instant collectedAt
    ) {
        if (payload == null || payload.externalJobId() == null || payload.externalJobId().isBlank()) {
            throw new NormalizationException("External job ID is missing.");
        }

        JobSource jobSource = jobSourceRepository.findById(jobSourceId)
                .orElseThrow(() -> new IllegalStateException("JobSource not found: " + jobSourceId));
        if (!properties.allows(jobSource.getSourceCode())) {
            throw new NormalizationException("Source outside restricted collection scope");
        }
        CompanySource companySource = jobSource.getCompanySource();
        if (companySource == null || companySource.getCompany() == null) {
            throw new IllegalStateException("JobSource is not linked to a CompanySource/Company: " + jobSourceId);
        }
        Company company = companySource.getCompany();
        JobCollectionRun run = runId != null ? jobCollectionRunRepository.findById(runId).orElse(null) : null;

        NormalizedJob normalized = normalizationService.normalize(payload, company);
        String canonicalUrl = fingerprintService.canonicalizeUrl(normalized.canonicalUrl());
        String canonicalUrlHash = fingerprintService.canonicalUrlHash(normalized.canonicalUrl());
        String fingerprint = fingerprintService.dedupFingerprint(
                company.getId(), normalized.normalizedTitle(), normalized.roleCategory());
        String contentHash = fingerprintService.contentHash(normalized.title(), normalized.description());

        DedupResolution resolution = deduplicationService.resolve(
                jobSource, company, normalized, payload.externalJobId(), fingerprint, canonicalUrlHash);

        DedupDecision decision = resolution.decision();
        Job canonicalJob;
        ItemOutcome outcome;

        if (resolution.job() == null) {
            canonicalJob = createCanonicalJob(company, normalized, canonicalUrl, canonicalUrlHash, fingerprint, collectedAt);
            canonicalJob = jobRepository.save(canonicalJob);
            syncLocations(canonicalJob, normalized.locations());
            syncSkills(canonicalJob, normalized.description());

            JobSourceRecord record = ingestionService.createRecord(
                    canonicalJob, jobSource, companySource, payload, normalized,
                    contentHash, collectedAt, run, resolution);
            jobSourceRecordRepository.save(record);

            outcome = (decision == DedupDecision.POSSIBLE_DUPLICATE
                    || decision == DedupDecision.MANUAL_REVIEW_REQUIRED)
                    ? ItemOutcome.DUPLICATE_FLAGGED
                    : ItemOutcome.NEW_JOB;
        } else {
            canonicalJob = resolution.job();
            if (properties.restricted() && !properties.ownsAllSources(
                    jobSourceRecordRepository.findByJobId(canonicalJob.getId()))) {
                throw new NormalizationException("Canonical job outside restricted collection scope");
            }
            JobSourceCategory highestExisting = findHighestExistingAuthority(canonicalJob.getId());
            boolean materiallyChanged = refreshCanonicalJob(
                    canonicalJob, normalized, canonicalUrl, canonicalUrlHash,
                    jobSource.getSourceCategory(), highestExisting, collectedAt);
            canonicalJob = jobRepository.save(canonicalJob);
            syncLocations(canonicalJob, normalized.locations());
            boolean skillsChanged = syncSkills(canonicalJob, normalized.description());

            if ((materiallyChanged || skillsChanged) && jobMatchRepository != null) {
                jobMatchRepository.markLatestStaleByJobId(canonicalJob.getId());
            }

            boolean sameContent = resolution.existingRecord() != null
                    && contentHash.equals(resolution.existingRecord().getContentHash());
            if (resolution.existingRecord() != null) {
                JobSourceRecord existing = resolution.existingRecord();
                ingestionService.updateObservation(existing, payload, contentHash, collectedAt, run, resolution);
                jobSourceRecordRepository.save(existing);
            } else {
                JobSourceRecord record = ingestionService.createRecord(
                        canonicalJob, jobSource, companySource, payload, normalized,
                        contentHash, collectedAt, run, resolution);
                jobSourceRecordRepository.save(record);
            }

            outcome = decision == DedupDecision.REPOSTED_JOB
                    ? ItemOutcome.REPOSTED
                    : sameContent && !materiallyChanged ? ItemOutcome.UNCHANGED : ItemOutcome.UPDATED;
        }

        return outcome;
    }

    private Job createCanonicalJob(
            Company company,
            NormalizedJob normalized,
            String canonicalUrl,
            String canonicalUrlHash,
            String fingerprint,
            Instant collectedAt
    ) {
        Job job = new Job();
        job.setCompany(company);
        job.setCanonicalUrl(truncate(canonicalUrl, 1000));
        job.setCanonicalUrlHash(canonicalUrlHash);
        job.setDedupFingerprint(fingerprint);
        job.setTitle(truncate(normalized.title(), 255));
        job.setNormalizedTitle(truncate(normalized.normalizedTitle(), 255));
        job.setRoleCategory(normalized.roleCategory());
        job.setWorkMode(normalized.workMode() != null ? normalized.workMode() : WorkMode.UNSPECIFIED);
        job.setEmploymentType(normalized.employmentType() != null
                ? normalized.employmentType()
                : JobEmploymentType.UNKNOWN);
        job.setDescription(normalized.description());
        applyExperience(job, normalized.description());
        job.setPostedAt(normalized.publishedAt());
        job.setStatus(JobStatus.ACTIVE);
        job.setFirstSeenAt(collectedAt);
        job.setLastSeenAt(collectedAt);
        job.setRepostCount(0);
        return job;
    }

    /**
     * Refreshes safe fields on an existing canonical job without overwriting verified
     * non-null values with nulls, and advances {@code lastSeenAt} (and handles reposts)
     * strictly via {@link Job#recordSuccessfulObservation(Instant)}.
     */
    private JobSourceCategory findHighestExistingAuthority(UUID jobId) {
        List<JobSourceRecord> existingRecords = jobSourceRecordRepository.findByJobId(jobId);
        JobSourceCategory best = null;
        int bestPriority = Integer.MAX_VALUE;
        for (JobSourceRecord rec : existingRecords) {
            if (rec.getJobSource() == null || rec.getJobSource().getSourceCategory() == null) {
                continue;
            }
            JobSourceCategory cat = rec.getJobSource().getSourceCategory();
            int p = sourceAuthorityPolicy.priorityOf(cat);
            if (p < bestPriority) {
                bestPriority = p;
                best = cat;
            }
        }
        return best;
    }

    private boolean refreshCanonicalJob(
            Job job,
            NormalizedJob normalized,
            String candidateCanonicalUrl,
            String candidateCanonicalUrlHash,
            JobSourceCategory candidateCategory,
            JobSourceCategory highestExistingCategory,
            Instant collectedAt
    ) {
        boolean canOverwrite = sourceAuthorityPolicy.canOverwriteAuthoritativeField(
                highestExistingCategory, candidateCategory);
        boolean materiallyChanged = false;

        // Upgrade canonical URL only when incoming source has strictly higher authority
        // (lower numeric priority), never downgrading an official/ATS link to an aggregator URL.
        String preferredUrl = sourceAuthorityPolicy.choosePreferredUrl(
                job.getCanonicalUrl(), highestExistingCategory,
                candidateCanonicalUrl, candidateCategory);
        if (preferredUrl != null && !preferredUrl.equals(job.getCanonicalUrl())) {
            job.setCanonicalUrl(truncate(preferredUrl, 1000));
            if (candidateCanonicalUrlHash != null && !candidateCanonicalUrlHash.isBlank()) {
                job.setCanonicalUrlHash(candidateCanonicalUrlHash);
            }
            materiallyChanged = true;
        }

        if (normalized.title() != null && !normalized.title().isBlank()) {
            boolean titleMissing = job.getTitle() == null || job.getTitle().isBlank();
            if (canOverwrite || titleMissing) {
                String newTitle = truncate(normalized.title(), 255);
                if (!newTitle.equals(job.getTitle())) {
                    materiallyChanged = true;
                }
                job.setTitle(newTitle);
                job.setNormalizedTitle(truncate(normalized.normalizedTitle(), 255));
                if (job.getRoleCategory() != normalized.roleCategory()) {
                    job.setRoleCategory(normalized.roleCategory());
                    materiallyChanged = true;
                }
            }
        }
        if (normalized.description() != null && !normalized.description().isBlank()) {
            boolean descMissing = job.getDescription() == null || job.getDescription().isBlank();
            if (canOverwrite || descMissing) {
                if (!normalized.description().equals(job.getDescription())) {
                    materiallyChanged = true;
                }
                var oldRange = JobNormalizationService.experienceRange(job.getDescription());
                boolean derived = oldRange.isPresent() && job.getExperienceMinYears() != null
                        && job.getExperienceMaxYears() != null
                        && oldRange.get().min().compareTo(job.getExperienceMinYears()) == 0
                        && oldRange.get().max().compareTo(job.getExperienceMaxYears()) == 0;
                job.setDescription(normalized.description());
                var newRange = JobNormalizationService.experienceRange(normalized.description());
                boolean missing = job.getExperienceMinYears() == null && job.getExperienceMaxYears() == null;
                if (newRange.isPresent() && (missing || (derived && !newRange.equals(oldRange)))) {
                    job.setExperienceMinYears(newRange.get().min());
                    job.setExperienceMaxYears(newRange.get().max());
                    materiallyChanged = true;
                }
            }
        }
        if (normalized.workMode() != null && normalized.workMode() != WorkMode.UNSPECIFIED) {
            boolean wmMissing = job.getWorkMode() == null || job.getWorkMode() == WorkMode.UNSPECIFIED;
            if (canOverwrite || wmMissing) {
                if (normalized.workMode() != job.getWorkMode()) {
                    materiallyChanged = true;
                }
                job.setWorkMode(normalized.workMode());
            }
        }
        if (normalized.employmentType() != null && normalized.employmentType() != JobEmploymentType.UNKNOWN) {
            boolean empMissing = job.getEmploymentType() == null || job.getEmploymentType() == JobEmploymentType.UNKNOWN;
            if (canOverwrite || empMissing) {
                if (normalized.employmentType() != job.getEmploymentType()) {
                    materiallyChanged = true;
                }
                job.setEmploymentType(normalized.employmentType());
            }
        }
        if (job.getPostedAt() == null && normalized.publishedAt() != null) {
            job.setPostedAt(normalized.publishedAt());
        }
        job.recordSuccessfulObservation(collectedAt);
        return materiallyChanged;
    }

    private static void applyExperience(Job job, String description) {
        JobNormalizationService.experienceRange(description).ifPresent(range -> {
            job.setExperienceMinYears(range.min());
            job.setExperienceMaxYears(range.max());
        });
    }

    private void syncLocations(Job job, List<NormalizedLocation> locations) {
        if (locations == null || locations.isEmpty()) {
            return;
        }
        List<JobLocation> existing = jobLocationRepository.findByJobId(job.getId());
        Set<String> existingKeys = new HashSet<>();
        for (JobLocation loc : existing) {
            existingKeys.add(dedupKey(loc.getCity(), loc.getCountryCode(), loc.isRemote()));
        }
        for (NormalizedLocation loc : locations) {
            String key = loc.dedupKey();
            if (existingKeys.add(key)) {
                JobLocation entity = new JobLocation();
                entity.setJob(job);
                entity.setCity(truncate(loc.city(), 100));
                entity.setState(truncate(loc.state(), 100));
                entity.setCountryCode(loc.countryCode() != null && loc.countryCode().length() == 2
                        ? loc.countryCode().toUpperCase()
                        : "IN");
                entity.setRemote(loc.remote());
                entity.setRawLocationText(truncate(
                        loc.rawText() != null && !loc.rawText().isBlank() ? loc.rawText() : "Unspecified",
                        255));
                jobLocationRepository.save(entity);
            }
        }
    }

    private boolean syncSkills(Job job, String description) {
        if (skillExtractorService == null || jobSkillRepository == null || skillRepository == null) {
            return false;
        }
        if (description == null || description.isBlank()) {
            return false;
        }
        List<JobSkillExtractorService.ExtractedSkill> extracted = skillExtractorService.extract(description);
        if (extracted.isEmpty()) {
            return false;
        }
        List<JobSkill> existing = jobSkillRepository.findByJobId(job.getId());
        Set<String> existingNormalized = new HashSet<>();
        for (JobSkill js : existing) {
            if (js.getSkill() != null && js.getSkill().getNormalizedName() != null) {
                existingNormalized.add(js.getSkill().getNormalizedName().toLowerCase(java.util.Locale.ROOT));
            }
        }
        boolean added = false;
        for (JobSkillExtractorService.ExtractedSkill item : extracted) {
            if (existingNormalized.contains(item.normalizedName())) {
                continue;
            }
            Skill skill = skillRepository.findByNormalizedName(item.normalizedName())
                    .orElseGet(() -> {
                        Skill created = new Skill();
                        created.setName(truncate(item.displayName(), 100));
                        created.setNormalizedName(truncate(item.normalizedName(), 100));
                        created.setCategory(item.category());
                        try {
                            return skillRepository.saveAndFlush(created);
                        } catch (DataIntegrityViolationException ex) {
                            return skillRepository.findByNormalizedName(item.normalizedName()).orElse(null);
                        }
                    });
            if (skill == null) {
                continue;
            }
            JobSkill js = new JobSkill();
            js.setJob(job);
            js.setSkill(skill);
            js.setRequirementType(item.requirementType());
            jobSkillRepository.save(js);
            existingNormalized.add(item.normalizedName());
            added = true;
        }
        return added;
    }

    private int markUnseenSourceRecordsInactive(UUID jobSourceId, Instant collectedAt) {
        Integer updated = requiresNewTx.execute(status ->
                jobSourceRecordRepository.markRecordsInactiveNotSeenSince(jobSourceId, collectedAt, collectedAt));
        return updated == null ? 0 : updated;
    }

    private static String dedupKey(String city, String countryCode, boolean remote) {
        return (city == null ? "" : city.toLowerCase()) + "|"
                + (countryCode == null ? "" : countryCode.toUpperCase()) + "|" + remote;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null || value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }

    private enum ItemOutcome {
        NEW_JOB,
        DUPLICATE_FLAGGED,
        UPDATED,
        UNCHANGED,
        REPOSTED,
        FAILED
    }
}
