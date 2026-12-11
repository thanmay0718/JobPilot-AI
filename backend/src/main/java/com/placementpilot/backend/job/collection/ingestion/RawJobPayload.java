package com.placementpilot.backend.job.collection.ingestion;

import java.time.Instant;

/**
 * A single raw job observation exactly as returned by a provider, before normalization.
 * The provider's raw JSON for the individual entry is preserved verbatim.
 *
 * @param externalJobId    provider-specific stable job identifier (never fabricated)
 * @param title            job title as returned by the provider
 * @param descriptionHtml  HTML description if the provider exposes one (sanitized later)
 * @param descriptionPlain plain-text description if the provider exposes one
 * @param locationTexts    provider location strings (primary first, then secondary)
 * @param workplaceTypeHint canonical token: ONSITE / HYBRID / REMOTE, or null when unavailable
 * @param employmentTypeHint canonical token: FULL_TIME / PART_TIME / INTERNSHIP / CONTRACT /
 *                           TEMPORARY, or null when unavailable
 * @param department       department or null
 * @param team             team or null
 * @param jobUrl           hosted posting URL (canonical URL candidate)
 * @param applyUrl         direct application URL or null
 * @param publishedAt      provider publication timestamp normalized to UTC, or null when unavailable
 * @param rawJson          the provider's raw JSON for this entry
 */
public record RawJobPayload(
        String externalJobId,
        String title,
        String descriptionHtml,
        String descriptionPlain,
        java.util.List<String> locationTexts,
        String workplaceTypeHint,
        String employmentTypeHint,
        String department,
        String team,
        String jobUrl,
        String applyUrl,
        Instant publishedAt,
        String rawJson) {
}
