package com.placementpilot.backend.job.collection.adapter.ashby;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.job.collection.CollectionErrorCategories;
import com.placementpilot.backend.job.collection.adapter.AdapterContext;
import com.placementpilot.backend.job.collection.adapter.AdapterResult;
import com.placementpilot.backend.job.collection.adapter.AdapterSupport;
import com.placementpilot.backend.job.collection.adapter.JobSourceAdapter;
import com.placementpilot.backend.job.collection.http.ProviderHttpClient;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLException;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Ashby public posting API adapter.
 * Endpoint (verified against https://developers.ashbyhq.com/docs/public-job-posting-api):
 * {@code GET https://api.ashbyhq.com/posting-api/job-board/{JOB_BOARD_NAME}} — a single
 * unpaginated response of published postings. The board name is the verified
 * {@code company_sources.ats_tenant_identifier}. No authenticated or private endpoints are used.
 */
@Component
public class AshbyJobAdapter implements JobSourceAdapter {

    private static final Logger log = LoggerFactory.getLogger(AshbyJobAdapter.class);
    static final String API_BASE = "https://api.ashbyhq.com/posting-api/job-board/";
    private static final Pattern TENANT_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,200}");

    private final ProviderHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public AshbyJobAdapter(ProviderHttpClient httpClient, ObjectMapper objectMapper) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public AtsPlatform platform() {
        return AtsPlatform.ASHBY;
    }

    @Override
    public AdapterResult collect(AdapterContext context) {
        long startNanos = System.nanoTime();
        if (!TENANT_PATTERN.matcher(context.tenantIdentifier()).matches()) {
            return AdapterResult.failure(CollectionErrorCategories.CONFIGURATION_INVALID, null, 0,
                    "Ashby board name has an invalid format.");
        }
        URI uri = URI.create(API_BASE + context.tenantIdentifier());
        try {
            context.acquireRequestPermission();
            ProviderHttpClient.ProviderHttpResponse response = httpClient.get(uri, context.maxResponseBytes());
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (response.statusCode() == 429) {
                return AdapterResult.failure(CollectionErrorCategories.RATE_LIMITED, 429, durationMs,
                        "Ashby rate limit reached.");
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return AdapterResult.failure(CollectionErrorCategories.forHttpStatus(response.statusCode()),
                        response.statusCode(), durationMs, "Unexpected HTTP status from Ashby posting API.");
            }

            JsonNode root;
            try {
                root = objectMapper.readTree(response.body());
            } catch (Exception ex) {
                return AdapterResult.failure(CollectionErrorCategories.MALFORMED_RESPONSE, response.statusCode(),
                        durationMs, "Ashby response is not valid JSON.");
            }
            JsonNode jobs = root.get("jobs");
            if (jobs == null || !jobs.isArray()) {
                return AdapterResult.failure(CollectionErrorCategories.MALFORMED_RESPONSE, response.statusCode(),
                        durationMs, "Ashby response is missing the jobs array.");
            }

            List<RawJobPayload> payloads = new ArrayList<>();
            for (JsonNode job : jobs) {
                RawJobPayload payload = toPayload(job);
                if (payload != null) {
                    payloads.add(payload);
                }
            }
            log.info("Ashby source={} status={} raw={} accepted={} missingIdentity={}",
                    context.jobSource().getId(), response.statusCode(), jobs.size(), payloads.size(),
                    jobs.size() - payloads.size());
            return AdapterResult.success(payloads, response.statusCode(), durationMs);
        } catch (SocketTimeoutException ex) {
            return AdapterResult.failure(CollectionErrorCategories.TIMEOUT, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "Ashby request timed out.");
        } catch (com.placementpilot.backend.job.collection.http.ResponseTooLargeException ex) {
            return AdapterResult.failure(CollectionErrorCategories.RESPONSE_TOO_LARGE, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, ex.getMessage());
        } catch (SSLException ex) {
            return AdapterResult.failure(CollectionErrorCategories.TLS_ERROR, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "TLS failure contacting Ashby.");
        } catch (IOException ex) {
            log.warn("Ashby collection network failure: {}", ex.getMessage());
            return AdapterResult.failure(CollectionErrorCategories.NETWORK_ERROR, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "Network failure contacting Ashby.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return AdapterResult.failure(CollectionErrorCategories.INTERRUPTED, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "Collection interrupted.");
        }
    }

    /**
     * Converts one Ashby job entry; returns null for entries missing required identity
     * fields so a single malformed entry never fails the run. The documented {@code id}
     * field is optional in practice; when absent, the {@code jobUrl} path segment is used
     * as the stable external identifier. Unlisted-but-published postings
     * ({@code isListed=false}) are still public and are collected; the flag is preserved
     * in the raw payload.
     */
    private RawJobPayload toPayload(JsonNode job) {
        String title = AdapterSupport.textOrNull(job, "title");
        String jobUrl = AdapterSupport.textOrNull(job, "jobUrl");
        if (title == null || jobUrl == null) {
            return null;
        }
        String externalId = AdapterSupport.textOrNull(job, "id");
        if (externalId == null) {
            externalId = externalIdFromUrl(jobUrl);
        }
        if (externalId == null) {
            return null;
        }

        List<String> locationTexts = new ArrayList<>();
        String primaryLocation = AdapterSupport.textOrNull(job, "location");
        if (primaryLocation != null) {
            locationTexts.add(primaryLocation);
        }
        JsonNode secondary = job.get("secondaryLocations");
        if (secondary != null && secondary.isArray()) {
            for (JsonNode node : secondary) {
                String value = AdapterSupport.textOrNull(node, "location");
                if (value != null && !locationTexts.contains(value)) {
                    locationTexts.add(value);
                }
            }
        }

        return new RawJobPayload(
                externalId,
                title,
                AdapterSupport.textOrNull(job, "descriptionHtml"),
                AdapterSupport.textOrNull(job, "descriptionPlain"),
                locationTexts,
                mapWorkplaceType(AdapterSupport.textOrNull(job, "workplaceType")),
                mapEmploymentType(AdapterSupport.textOrNull(job, "employmentType")),
                AdapterSupport.textOrNull(job, "department"),
                AdapterSupport.textOrNull(job, "team"),
                jobUrl,
                AdapterSupport.textOrNull(job, "applyUrl"),
                AdapterSupport.parseInstantOrNull(AdapterSupport.textOrNull(job, "publishedAt")),
                job.toString());
    }

    static String externalIdFromUrl(String jobUrl) {
        if (jobUrl == null || jobUrl.isBlank()) {
            return null;
        }
        String path = jobUrl.split("\\?", 2)[0];
        if (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        int slash = path.lastIndexOf('/');
        String segment = slash >= 0 ? path.substring(slash + 1) : path;
        return segment.isBlank() ? null : segment;
    }

    static String mapWorkplaceType(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "onsite", "on-site" -> "ONSITE";
            case "remote" -> "REMOTE";
            case "hybrid" -> "HYBRID";
            default -> null;
        };
    }

    static String mapEmploymentType(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(Locale.ROOT).replace('_', ' ')) {
            case "fulltime", "full time", "full-time" -> "FULL_TIME";
            case "parttime", "part time", "part-time" -> "PART_TIME";
            case "intern", "internship" -> "INTERNSHIP";
            case "contract", "contractor" -> "CONTRACT";
            case "temporary" -> "TEMPORARY";
            default -> null;
        };
    }
}
