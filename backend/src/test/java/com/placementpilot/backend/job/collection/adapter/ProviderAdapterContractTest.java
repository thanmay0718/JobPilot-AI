package com.placementpilot.backend.job.collection.adapter;

import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.job.collection.CollectionErrorCategories;
import com.placementpilot.backend.job.collection.ProviderRateLimiter;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import com.placementpilot.backend.job.collection.scheduler.JobCollectionProperties;
import com.placementpilot.backend.job.entity.JobSource;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Reusable offline contract test verifying both company-specific ATS adapters
 * and multi-company aggregator adapters (represented by a test-only synthetic
 * adapter that is NEVER registered in production).
 */
class ProviderAdapterContractTest {

    private final ProviderRateLimiter rateLimiter = new ProviderRateLimiter();

    @Test
    void aggregatorAdapterDoesNotRequireCompanyTenantIdentifier() {
        JobSourceAdapter syntheticAggregator = new SyntheticAggregatorAdapter(
                List.of(new RawJobPayload(
                        "syn-101",
                        "Java Backend Developer",
                        null,
                        "Build Spring Boot services.",
                        List.of("Hyderabad, India"),
                        "HYBRID",
                        "FULL_TIME",
                        "Engineering",
                        "Platform",
                        "https://careers.acme.example/jobs/101?utm_source=agg",
                        "https://careers.acme.example/jobs/101/apply",
                        Instant.parse("2026-12-27T08:00:00Z"),
                        "{\"id\":\"syn-101\"}"
                )),
                null
        );

        AdapterRegistry registry = new AdapterRegistry(List.of(syntheticAggregator), rateLimiter);
        JobSource source = new JobSource();
        source.setId(UUID.randomUUID());
        source.setSourceCode("SYNTHETIC_AGG");
        source.setAtsPlatform(AtsPlatform.UNKNOWN);
        source.setRateLimitPerMinute(60);

        // Must NOT throw when CompanySource / atsTenantIdentifier is absent for aggregator adapters.
        AdapterContext ctx = registry.buildContext(source, Instant.now(), 1024 * 1024);
        assertThat(ctx.tenantIdentifier()).isEmpty();
        assertThat(ctx.maxPagesPerRun()).isEqualTo(AdapterContext.DEFAULT_MAX_PAGES_PER_RUN);
        assertThat(ctx.maxJobsPerRun()).isEqualTo(AdapterContext.DEFAULT_MAX_JOBS_PER_RUN);

        AdapterResult result = syntheticAggregator.collect(ctx);
        assertThat(result.success()).isTrue();
        assertThat(result.payloads()).hasSize(1);
        assertThat(result.payloads().get(0).externalJobId()).isEqualTo("syn-101");

        ProviderDescriptor desc = syntheticAggregator.descriptor();
        assertThat(desc.category()).isEqualTo(ProviderCategory.AGGREGATOR);
        assertThat(desc.requiresCompanyTenant()).isFalse();
        assertThat(desc.defaultPriority()).isEqualTo(3);
    }

    @Test
    void companyAtsAdapterRequiresVerifiedTenantIdentifier() {
        JobSourceAdapter dummyAts = new JobSourceAdapter() {
            @Override public AtsPlatform platform() { return AtsPlatform.GREENHOUSE; }
            @Override public AdapterResult collect(AdapterContext context) {
                return AdapterResult.success(List.of(), 200, 10L);
            }
        };

        AdapterRegistry registry = new AdapterRegistry(List.of(dummyAts), rateLimiter);
        JobSource source = new JobSource();
        source.setId(UUID.randomUUID());
        source.setSourceCode("GH_NO_TENANT");
        source.setAtsPlatform(AtsPlatform.GREENHOUSE);
        source.setRateLimitPerMinute(60);

        assertThatThrownBy(() -> registry.buildContext(source, Instant.now(), 1024 * 1024))
                .isInstanceOf(com.placementpilot.backend.common.exception.BusinessValidationException.class);
    }

    @Test
    void handlesEmptyResponseRateLimitAndServerErrorsWithoutPartialData() {
        JobSource source = new JobSource();
        source.setAtsPlatform(AtsPlatform.UNKNOWN);
        source.setRateLimitPerMinute(60);
        AdapterContext ctx = new AdapterContext(source, "", Instant.now(), 1024 * 1024, rateLimiter);

        AdapterResult empty = new SyntheticAggregatorAdapter(List.of(), null).collect(ctx);
        assertThat(empty.success()).isTrue();
        assertThat(empty.payloads()).isEmpty();

        AdapterResult rateLimited = new SyntheticAggregatorAdapter(List.of(),
                AdapterResult.failure(CollectionErrorCategories.RATE_LIMITED, 429, 25L, "HTTP 429")).collect(ctx);
        assertThat(rateLimited.success()).isFalse();
        assertThat(rateLimited.errorCategory()).isEqualTo(CollectionErrorCategories.RATE_LIMITED);
        assertThat(rateLimited.payloads()).isEmpty();

        AdapterResult serverErr = new SyntheticAggregatorAdapter(List.of(),
                AdapterResult.failure("HTTP_503", 503, 30L, "Unavailable")).collect(ctx);
        assertThat(serverErr.success()).isFalse();
        assertThat(serverErr.httpStatus()).isEqualTo(503);
    }

    @Test
    void newProviderConfigurationDefaultsToDisabled() {
        JobCollectionProperties props = new JobCollectionProperties();
        JobCollectionProperties.ProviderSettings unknown = props.settingsFor("NEW_FUTURE_PROVIDER");
        assertThat(unknown.isEnabled()).isFalse();
        assertThat(unknown.getMaxPagesPerRun()).isEqualTo(50);
        assertThat(unknown.getMaxJobsPerRun()).isEqualTo(500);
        assertThat(unknown.getRateLimitPerMinute()).isEqualTo(30);
    }

    /** Test-only offline synthetic aggregator fixture (never registered as a Spring bean). */
    private static class SyntheticAggregatorAdapter implements JobSourceAdapter {
        private final List<RawJobPayload> payloads;
        private final AdapterResult forcedFailure;

        SyntheticAggregatorAdapter(List<RawJobPayload> payloads, AdapterResult forcedFailure) {
            this.payloads = payloads;
            this.forcedFailure = forcedFailure;
        }

        @Override public AtsPlatform platform() { return AtsPlatform.UNKNOWN; }
        @Override public String providerCode() { return "SYNTHETIC_AGGREGATOR"; }
        @Override public ProviderCategory category() { return ProviderCategory.AGGREGATOR; }
        @Override public boolean requiresCompanyTenant() { return false; }

        @Override
        public AdapterResult collect(AdapterContext context) {
            if (forcedFailure != null) {
                return forcedFailure;
            }
            return AdapterResult.success(payloads, 200, 12L);
        }
    }
}
