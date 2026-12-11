package com.placementpilot.backend.job.collection.adapter;

import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.job.entity.JobSource;

/**
 * Contract for a public job board provider adapter. Adapters fetch raw job listings,
 * handle pagination/rate limits/timeouts, and return structured {@link com.placementpilot.backend.job.collection.ingestion.RawJobPayload}s.
 * They never modify canonical job lifecycle state. Adding a provider means adding an
 * implementation of this interface — orchestration logic stays unchanged.
 */
public interface JobSourceAdapter {

    AtsPlatform platform();

    default boolean supports(JobSource jobSource) {
        return jobSource.getAtsPlatform() == platform();
    }

    AdapterResult collect(AdapterContext context);
}
