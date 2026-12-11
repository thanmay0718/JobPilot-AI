package com.placementpilot.backend.job.collection.normalization;

import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.WorkMode;

import java.time.Instant;
import java.util.List;

/**
 * Provider-agnostic normalized representation of one raw job observation, ready for
 * deduplication and canonical storage. Deterministically derived from a
 * {@link RawJobPayload}; the original values remain available in the raw payload.
 */
public record NormalizedJob(
        String title,
        String normalizedTitle,
        String canonicalUrl,
        String applyUrl,
        String description,
        RoleCategory roleCategory,
        WorkMode workMode,
        JobEmploymentType employmentType,
        String department,
        Instant publishedAt,
        List<NormalizedLocation> locations) {
}
