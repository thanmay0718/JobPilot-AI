package com.placementpilot.backend.job.collection.deduplication;

import com.placementpilot.backend.job.collection.adapter.ProviderCategory;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import org.springframework.stereotype.Component;

/**
 * Defines deterministic source authority and conflict-resolution rules when the
 * same canonical job is observed across multiple platforms.
 *
 * <p>Priority (lower value = higher authority):</p>
 * <ol>
 *   <li>Verified official company career portal (1)</li>
 *   <li>Verified official ATS posting (2)</li>
 *   <li>Authorized job aggregator (3)</li>
 *   <li>Other approved discovery source (4)</li>
 * </ol>
 */
@Component
public class SourceAuthorityPolicy {

    public ProviderCategory classify(JobSource source) {
        if (source == null || source.getSourceCategory() == null) {
            return ProviderCategory.OTHER;
        }
        return classify(source.getSourceCategory());
    }

    public ProviderCategory classify(JobSourceCategory sourceCategory) {
        if (sourceCategory == null) {
            return ProviderCategory.OTHER;
        }
        return switch (sourceCategory) {
            case COMPANY_CAREER_PAGE -> ProviderCategory.COMPANY_CAREER_PORTAL;
            case ATS_PLATFORM, DIRECT_FEED -> ProviderCategory.COMPANY_ATS;
            case AGGREGATOR -> ProviderCategory.AGGREGATOR;
        };
    }

    public int priorityOf(JobSource source) {
        return classify(source).defaultPriority();
    }

    public int priorityOf(JobSourceCategory category) {
        return classify(category).defaultPriority();
    }

    /**
     * Returns {@code true} if {@code candidate} is strictly more authoritative than {@code existing},
     * or equally authoritative (allowing non-blank updates from same-tier sources).
     */
    public boolean canOverwriteAuthoritativeField(JobSourceCategory existing, JobSourceCategory candidate) {
        if (candidate == null) {
            return false;
        }
        if (existing == null) {
            return true;
        }
        return priorityOf(candidate) <= priorityOf(existing);
    }

    /**
     * Selects the preferred official application URL, never replacing a verified higher-authority
     * URL with a lower-authority aggregator link.
     */
    public String choosePreferredUrl(
            String existingUrl,
            JobSourceCategory existingCategory,
            String candidateUrl,
            JobSourceCategory candidateCategory
    ) {
        boolean hasExisting = existingUrl != null && !existingUrl.isBlank();
        boolean hasCandidate = candidateUrl != null && !candidateUrl.isBlank();
        if (!hasCandidate) {
            return existingUrl;
        }
        if (!hasExisting) {
            return candidateUrl;
        }
        if (priorityOf(candidateCategory) < priorityOf(existingCategory)) {
            return candidateUrl;
        }
        return existingUrl;
    }
}
