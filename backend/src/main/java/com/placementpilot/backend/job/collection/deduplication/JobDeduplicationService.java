package com.placementpilot.backend.job.collection.deduplication;

import com.placementpilot.backend.job.collection.normalization.NormalizedJob;
import com.placementpilot.backend.job.collection.normalization.NormalizedLocation;
import com.placementpilot.backend.job.entity.DedupDecision;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSourceRecordRepository;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Three-level job deduplication (ADR-008):
 * <ol>
 *   <li><b>Level 1 — exact external identity</b>: (job_source_id, external_job_id) on
 *       {@code job_source_records}.</li>
 *   <li><b>Level 2/3 — same company identity</b>: canonical URL hash, then
 *       {@code dedup_fingerprint} (company + normalized title + role category) refined by
 *       location overlap and employment compatibility.</li>
 * </ol>
 * Uncertain matches are never silently merged: a new canonical job is created and the
 * observation is flagged POSSIBLE_DUPLICATE or MANUAL_REVIEW_REQUIRED with evidence.
 */
@Service
public class JobDeduplicationService {

    private final JobSourceRecordRepository jobSourceRecordRepository;
    private final JobRepository jobRepository;
    private final JobLocationRepository jobLocationRepository;

    public JobDeduplicationService(JobSourceRecordRepository jobSourceRecordRepository,
                                   JobRepository jobRepository,
                                   JobLocationRepository jobLocationRepository) {
        this.jobSourceRecordRepository = jobSourceRecordRepository;
        this.jobRepository = jobRepository;
        this.jobLocationRepository = jobLocationRepository;
    }

    public DedupResolution resolve(JobSource jobSource,
                                   Company company,
                                   NormalizedJob normalized,
                                   String externalJobId,
                                   String fingerprint,
                                   String canonicalUrlHash) {

        // Level 1 — exact external identity for this source.
        Optional<JobSourceRecord> existingRecord =
                jobSourceRecordRepository.findByJobSourceIdAndExternalJobId(jobSource.getId(), externalJobId);
        if (existingRecord.isPresent()) {
            Job job = existingRecord.get().getJob();
            if (job.getStatus() != com.placementpilot.backend.job.entity.JobStatus.ACTIVE) {
                return new DedupResolution(DedupDecision.REPOSTED_JOB, job, existingRecord.get(),
                        "level=SOURCE_EXTERNAL_ID;jobStatus=" + job.getStatus());
            }
            return new DedupResolution(DedupDecision.SAME_SOURCE_OBSERVATION, job, existingRecord.get(),
                    "level=SOURCE_EXTERNAL_ID");
        }

        // Canonical URL identity (normalized, tracking parameters stripped).
        Optional<Job> byUrl = jobRepository.findByCanonicalUrlHash(canonicalUrlHash);
        if (byUrl.isPresent()) {
            Job job = byUrl.get();
            if (job.getStatus() != com.placementpilot.backend.job.entity.JobStatus.ACTIVE) {
                return new DedupResolution(DedupDecision.REPOSTED_JOB, job, null,
                        "level=CANONICAL_URL;jobStatus=" + job.getStatus());
            }
            return new DedupResolution(DedupDecision.EXISTING_JOB_UPDATED, job, null, "level=CANONICAL_URL");
        }

        // Level 2/3 — company + fingerprint, refined by location and employment evidence.
        List<Job> candidates = jobRepository.findByCompanyIdAndDedupFingerprint(company.getId(), fingerprint);
        List<Job> activeCandidates = candidates.stream()
                .filter(candidate -> byUrl.map(found -> !found.getId().equals(candidate.getId())).orElse(true))
                .toList();
        if (activeCandidates.isEmpty()) {
            return new DedupResolution(DedupDecision.NEW_JOB, null, null, "no fingerprint candidates");
        }

        Set<String> newLocationKeys = normalized.locations().stream()
                .map(NormalizedLocation::dedupKey)
                .collect(Collectors.toSet());

        if (newLocationKeys.isEmpty()) {
            String evidence = "location unavailable on new observation; candidates="
                    + candidateIds(activeCandidates);
            return new DedupResolution(DedupDecision.MANUAL_REVIEW_REQUIRED, null, null, evidence);
        }

        // Prefer the most recently observed candidate whose secondary evidence confirms the match.
        List<Job> confirmed = activeCandidates.stream()
                .filter(candidate -> {
                    boolean locationOverlap = locationKeys(candidate.getId()).stream()
                            .anyMatch(newLocationKeys::contains);
                    boolean employmentCompatible = candidate.getEmploymentType() == normalized.employmentType()
                            || candidate.getEmploymentType() == JobEmploymentType.UNKNOWN
                            || normalized.employmentType() == JobEmploymentType.UNKNOWN;
                    // Exact source IDs and canonical URLs were checked above. Two distinct
                    // postings on one board can share the same title, city and contract.
                    return locationOverlap && employmentCompatible
                            && !jobSourceRecordRepository.existsByJobIdAndJobSourceId(
                                    candidate.getId(), jobSource.getId());
                })
                .toList();

        if (!confirmed.isEmpty()) {
            Job best = confirmed.stream()
                    .max(Comparator.comparing(Job::getLastSeenAt, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .orElseThrow();
            return new DedupResolution(DedupDecision.EXISTING_JOB_UPDATED, best, null,
                    "level=COMPANY_FINGERPRINT;locationsOverlap=true");
        }

        // Conflicting secondary evidence: never merge silently — flag and keep separate.
        String evidence = "fingerprint candidates=" + candidateIds(activeCandidates)
                + ";noCompatibleCrossSourceCandidate=true;"
                + "employmentCompatible="
                + activeCandidates.stream().anyMatch(candidate -> candidate.getEmploymentType() == normalized.employmentType()
                        || candidate.getEmploymentType() == JobEmploymentType.UNKNOWN
                        || normalized.employmentType() == JobEmploymentType.UNKNOWN);
        return new DedupResolution(DedupDecision.POSSIBLE_DUPLICATE, null, null, evidence);
    }

    private Set<String> locationKeys(UUID jobId) {
        return jobLocationRepository.findByJobId(jobId).stream()
                .map(JobDeduplicationService::locationKey)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    static String locationKey(JobLocation location) {
        if (location == null) {
            return null;
        }
        return (location.getCity() == null ? "" : location.getCity().toLowerCase()) + "|"
                + (location.getCountryCode() == null ? "" : location.getCountryCode().toUpperCase()) + "|"
                + location.isRemote();
    }

    private static String candidateIds(List<Job> candidates) {
        return candidates.stream()
                .limit(5)
                .map(candidate -> candidate.getId().toString())
                .collect(Collectors.joining(","));
    }
}
