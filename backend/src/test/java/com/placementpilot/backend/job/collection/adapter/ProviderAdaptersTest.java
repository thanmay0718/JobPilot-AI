package com.placementpilot.backend.job.collection.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.job.collection.CollectionErrorCategories;
import com.placementpilot.backend.job.collection.ProviderRateLimiter;
import com.placementpilot.backend.job.collection.adapter.ashby.AshbyJobAdapter;
import com.placementpilot.backend.job.collection.adapter.greenhouse.GreenhouseJobAdapter;
import com.placementpilot.backend.job.collection.adapter.lever.LeverJobAdapter;
import com.placementpilot.backend.job.collection.http.ProviderHttpClient;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import com.placementpilot.backend.job.entity.JobSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProviderAdaptersTest {

    private ProviderHttpClient httpClient;
    private ObjectMapper objectMapper;
    private ProviderRateLimiter rateLimiter;
    private GreenhouseJobAdapter greenhouseAdapter;
    private LeverJobAdapter leverAdapter;
    private AshbyJobAdapter ashbyAdapter;
    private AdapterRegistry adapterRegistry;

    @BeforeEach
    void setUp() {
        httpClient = Mockito.mock(ProviderHttpClient.class);
        objectMapper = new ObjectMapper();
        rateLimiter = new ProviderRateLimiter();
        greenhouseAdapter = new GreenhouseJobAdapter(httpClient, objectMapper);
        leverAdapter = new LeverJobAdapter(httpClient, objectMapper);
        ashbyAdapter = new AshbyJobAdapter(httpClient, objectMapper);
        adapterRegistry = new AdapterRegistry(
                List.of(greenhouseAdapter, leverAdapter, ashbyAdapter),
                rateLimiter
        );
    }

    // -------------------------------------------------------------------------
    // GREENHOUSE
    // -------------------------------------------------------------------------

    @Test
    void greenhouseValidResponseExtractsFieldsAndPreservesRawJson() throws Exception {
        String body = """
                {
                  "jobs": [
                    {
                      "id": 12345,
                      "title": "Software Engineer - Backend",
                      "updated_at": "2026-12-10T10:15:30+00:00",
                      "location": {"name": "Bengaluru, India"},
                      "absolute_url": "https://boards.greenhouse.io/acme/jobs/12345",
                      "content": "&lt;p&gt;Build Java services.&lt;/p&gt;",
                      "departments": [{"name": "Engineering"}],
                      "offices": [{"name": "Bengaluru"}],
                      "metadata": [{"name": "Employment Type", "value": "Full-Time"}]
                    }
                  ]
                }
                """;
        when(httpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, body, 10L));

        AdapterResult result = greenhouseAdapter.collect(context(AtsPlatform.GREENHOUSE, "acme"));

        assertThat(result.success()).isTrue();
        assertThat(result.httpStatus()).isEqualTo(200);
        assertThat(result.payloads()).hasSize(1);
        RawJobPayload p = result.payloads().get(0);
        assertThat(p.externalJobId()).isEqualTo("12345");
        assertThat(p.title()).isEqualTo("Software Engineer - Backend");
        assertThat(p.descriptionHtml()).contains("<p>Build Java services.</p>");
        assertThat(p.locationTexts()).contains("Bengaluru, India", "Bengaluru");
        assertThat(p.department()).isEqualTo("Engineering");
        assertThat(p.employmentTypeHint()).isEqualTo("FULL_TIME");
        assertThat(p.jobUrl()).isEqualTo("https://boards.greenhouse.io/acme/jobs/12345");
        assertThat(p.publishedAt()).isNull();
        assertThat(p.rawJson()).contains("12345");
    }

    @Test
    void greenhouseEmptyResponseIsSuccessfulWithZeroPayloads() throws Exception {
        when(httpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, "{\"jobs\":[]}", 10L));

        AdapterResult result = greenhouseAdapter.collect(context(AtsPlatform.GREENHOUSE, "acme"));

        assertThat(result.success()).isTrue();
        assertThat(result.payloads()).isEmpty();
    }

    @Test
    void greenhouseMissingOptionalFieldsHandledGracefully() throws Exception {
        String body = """
                {
                  "jobs": [
                    {
                      "id": 999,
                      "title": "SDE I",
                      "absolute_url": "https://boards.greenhouse.io/acme/jobs/999"
                    }
                  ]
                }
                """;
        when(httpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, body, 10L));

        AdapterResult result = greenhouseAdapter.collect(context(AtsPlatform.GREENHOUSE, "acme"));

        assertThat(result.success()).isTrue();
        assertThat(result.payloads()).hasSize(1);
        assertThat(result.payloads().get(0).publishedAt()).isNull();
        assertThat(result.payloads().get(0).locationTexts()).isEmpty();
    }

    @Test
    void greenhouseHandlesInvalidJson429500AndTimeout() throws Exception {
        when(httpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, "{not-json", 10L))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(429, "rate limited", 10L))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(500, "server error", 10L))
                .thenThrow(new SocketTimeoutException("read timed out"));

        AdapterContext ctx = context(AtsPlatform.GREENHOUSE, "acme");
        assertThat(greenhouseAdapter.collect(ctx).errorCategory()).isEqualTo(CollectionErrorCategories.MALFORMED_RESPONSE);
        assertThat(greenhouseAdapter.collect(ctx).errorCategory()).isEqualTo(CollectionErrorCategories.RATE_LIMITED);
        assertThat(greenhouseAdapter.collect(ctx).errorCategory()).isEqualTo("HTTP_500");
        assertThat(greenhouseAdapter.collect(ctx).errorCategory()).isEqualTo(CollectionErrorCategories.TIMEOUT);
    }

    @Test
    void missingTenantIdentifierIsRejectedWithoutFabrication() {
        JobSource source = new JobSource();
        source.setId(UUID.randomUUID());
        source.setAtsPlatform(AtsPlatform.GREENHOUSE);
        CompanySource cs = new CompanySource();
        cs.setAtsTenantIdentifier("   ");
        source.setCompanySource(cs);

        assertThatThrownBy(() -> adapterRegistry.buildContext(source, Instant.now(), 1024 * 1024))
                .isInstanceOf(BusinessValidationException.class);
    }

    // -------------------------------------------------------------------------
    // LEVER
    // -------------------------------------------------------------------------

    @Test
    void leverValidResponseAndPagination() throws Exception {
        StringBuilder page1 = new StringBuilder("[");
        for (int i = 0; i < 100; i++) {
            if (i > 0) page1.append(',');
            page1.append("""
                    {
                      "id": "lev-%d",
                      "text": "Java Backend Developer %d",
                      "hostedUrl": "https://jobs.lever.co/acme/lev-%d",
                      "applyUrl": "https://jobs.lever.co/acme/lev-%d/apply",
                      "categories": {"location": "Bengaluru", "commitment": "Full-time", "team": "Platform"},
                      "workplaceType": "hybrid",
                      "description": "<p>Java 21</p>",
                      "createdAt": 1733824800000
                    }
                    """.formatted(i, i, i, i));
        }
        page1.append("]");

        String page2 = """
                [
                  {
                    "id": "lev-100",
                    "text": "Software Engineering Intern",
                    "hostedUrl": "https://jobs.lever.co/acme/lev-100",
                    "categories": {"location": "Remote", "commitment": "Intern"}
                  }
                ]
                """;

        when(httpClient.get(URI.create("https://api.lever.co/v0/postings/acme?mode=json&skip=0&limit=100"), 1048576))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, page1.toString(), 10L));
        when(httpClient.get(URI.create("https://api.lever.co/v0/postings/acme?mode=json&skip=100&limit=100"), 1048576))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, page2, 10L));

        AdapterResult result = leverAdapter.collect(context(AtsPlatform.LEVER, "acme"));

        assertThat(result.success()).isTrue();
        assertThat(result.payloads()).hasSize(101);
        verify(httpClient, times(2)).get(any(URI.class), anyInt());
    }

    @Test
    void leverHandlesEmptyInvalidJson429500AndTimeout() throws Exception {
        when(httpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, "[]", 10L))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, "{}", 10L))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(429, "limit", 10L))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(500, "err", 10L))
                .thenThrow(new SocketTimeoutException("timeout"));

        AdapterContext ctx = context(AtsPlatform.LEVER, "acme");
        assertThat(leverAdapter.collect(ctx).success()).isTrue();
        assertThat(leverAdapter.collect(ctx).errorCategory()).isEqualTo(CollectionErrorCategories.MALFORMED_RESPONSE);
        assertThat(leverAdapter.collect(ctx).errorCategory()).isEqualTo(CollectionErrorCategories.RATE_LIMITED);
        assertThat(leverAdapter.collect(ctx).errorCategory()).isEqualTo("HTTP_500");
        assertThat(leverAdapter.collect(ctx).errorCategory()).isEqualTo(CollectionErrorCategories.TIMEOUT);
    }

    // -------------------------------------------------------------------------
    // ASHBY
    // -------------------------------------------------------------------------

    @Test
    void ashbyValidResponseAndMissingIdFallbackToUrlSegment() throws Exception {
        String body = """
                {
                  "jobs": [
                    {
                      "title": "Full Stack Developer",
                      "location": "Hyderabad, India",
                      "secondaryLocations": [{"location": "Remote"}],
                      "department": "Product",
                      "workplaceType": "Hybrid",
                      "employmentType": "FullTime",
                      "descriptionHtml": "<p>React + Java</p>",
                      "publishedAt": "2026-12-09T08:00:00Z",
                      "jobUrl": "https://jobs.ashbyhq.com/acme/11111111-2222-3333-4444-555555555555",
                      "applyUrl": "https://jobs.ashbyhq.com/acme/11111111-2222-3333-4444-555555555555/application",
                      "isListed": true
                    }
                  ]
                }
                """;
        when(httpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, body, 10L));

        AdapterResult result = ashbyAdapter.collect(context(AtsPlatform.ASHBY, "acme"));

        assertThat(result.success()).isTrue();
        assertThat(result.payloads()).hasSize(1);
        RawJobPayload p = result.payloads().get(0);
        assertThat(p.externalJobId()).isEqualTo("11111111-2222-3333-4444-555555555555");
        assertThat(p.locationTexts()).containsExactly("Hyderabad, India", "Remote");
        assertThat(p.workplaceTypeHint()).isEqualTo("HYBRID");
        assertThat(p.employmentTypeHint()).isEqualTo("FULL_TIME");
    }

    @Test
    void ashbyHandlesEmptyInvalidJson429500AndTimeout() throws Exception {
        when(httpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, "{\"jobs\":[]}", 10L))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, "invalid", 10L))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(429, "limit", 10L))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(500, "err", 10L))
                .thenThrow(new SocketTimeoutException("timeout"));

        AdapterContext ctx = context(AtsPlatform.ASHBY, "acme");
        assertThat(ashbyAdapter.collect(ctx).success()).isTrue();
        assertThat(ashbyAdapter.collect(ctx).errorCategory()).isEqualTo(CollectionErrorCategories.MALFORMED_RESPONSE);
        assertThat(ashbyAdapter.collect(ctx).errorCategory()).isEqualTo(CollectionErrorCategories.RATE_LIMITED);
        assertThat(ashbyAdapter.collect(ctx).errorCategory()).isEqualTo("HTTP_500");
        assertThat(ashbyAdapter.collect(ctx).errorCategory()).isEqualTo(CollectionErrorCategories.TIMEOUT);
    }

    private AdapterContext context(AtsPlatform platform, String tenant) {
        JobSource source = new JobSource();
        source.setId(UUID.randomUUID());
        source.setAtsPlatform(platform);
        source.setRateLimitPerMinute(6000);
        return new AdapterContext(source, tenant, Instant.now(), 1048576, rateLimiter);
    }
}
