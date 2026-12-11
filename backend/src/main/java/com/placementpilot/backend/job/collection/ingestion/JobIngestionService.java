package com.placementpilot.backend.job.collection.ingestion;

import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.job.collection.deduplication.DedupResolution;
import com.placementpilot.backend.job.entity.DedupDecision;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import com.placementpilot.backend.job.entity.ProcessingStatus;
import com.placementpilot.backend.job.entity.JobCollectionRun;
import com.placementpilot.backend.job.collection.normalization.NormalizedJob;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Persists raw source observations on {@code job_source_records}. The provider payload is
 * stored verbatim; processing state and dedup decisions are recorded for auditability.
 * Called within the canonical-storage transaction.
 */
@Service
public class JobIngestionService {

    /**
     * Creates a new provenance record linking an observation to a canonical job.
     */
    @Transactional
    public JobSourceRecord createRecord(Job job,
                                        JobSource jobSource,
                                        CompanySource companySource,
                                        RawJobPayload payload,
                                        NormalizedJob normalized,
                                        String contentHash,
                                        Instant collectedAt,
                                        JobCollectionRun run,
                                        DedupResolution resolution) {
        JobSourceRecord record = new JobSourceRecord();
        record.setJob(job);
        record.setJobSource(jobSource);
        record.setCompanySource(companySource);
        record.setExternalJobId(payload.externalJobId());
        record.setOriginalUrl(payload.jobUrl());
        record.setNormalizedUrl(normalized.canonicalUrl());
        record.setContentHash(contentHash);
        record.setCollectedAt(collectedAt);
        record.setFirstSeenAt(collectedAt);
        record.setLastSeenAt(collectedAt);
        record.setActiveAtSource(true);
        record.setRawPayload(payload.rawJson() == null ? "" : payload.rawJson());
        record.setProcessingStatus(ProcessingStatus.PROCESSED);
        record.setDedupDecision(resolution.decision());
        record.setDedupEvidence(truncate(resolution.evidence(), 1000));
        record.setCollectionRun(run);
        return record;
    }

    /**
     * Refreshes an existing Level-1 (same source, same external id) record with the latest
     * observation. First-seen timestamps are preserved.
     */
    @Transactional
    public void updateObservation(JobSourceRecord record,
                                  RawJobPayload payload,
                                  String contentHash,
                                  Instant collectedAt,
                                  JobCollectionRun run,
                                  DedupResolution resolution) {
        record.setOriginalUrl(payload.jobUrl());
        record.setContentHash(contentHash);
        record.setCollectedAt(collectedAt);
        record.setLastSeenAt(collectedAt);
        record.setActiveAtSource(true);
        record.setRawPayload(payload.rawJson() == null ? "" : payload.rawJson());
        record.setProcessingStatus(ProcessingStatus.PROCESSED);
        record.setProcessingErrorCategory(null);
        record.setDedupDecision(resolution.decision());
        record.setDedupEvidence(truncate(resolution.evidence(), 1000));
        record.setCollectionRun(run);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
