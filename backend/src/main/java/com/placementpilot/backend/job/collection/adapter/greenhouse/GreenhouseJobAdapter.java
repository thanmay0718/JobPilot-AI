package com.placementpilot.backend.job.collection.adapter.greenhouse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.job.collection.CollectionErrorCategories;
import com.placementpilot.backend.job.collection.adapter.AdapterResult;
import com.placementpilot.backend.job.collection.adapter.AdapterSupport;
import com.placementpilot.backend.job.collection.adapter.JobSourceAdapter;
import com.placementpilot.backend.job.collection.http.ProviderHttpClient;
import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import javax.net.ssl.SSLException;

/**
 * Greenhouse public Job Board API adapter.
 * Endpoint (verified against https://developers.greenhouse.io/job-board.html):
 * {@code GET https://boards-api.greenhouse.io/v1/boards/{board_token}/jobs?content=true}
 * — a single unpaginated response of all published job posts. The board token is the
 * verified {@code company_sources.ats_tenant_identifier}; it is never inferred from the
 * company name.
 */
@Component
public class GreenhouseJobAdapter implements JobSourceAdapter {

    private static final Logger log = LoggerFactory.getLogger(GreenhouseJobAdapter.class);
    static final String API_BASE = "https://boards-api.greenhouse.io/v1/boards/";
    private static final Pattern TENANT_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,200}");
    private static final Pattern INTERN_WORD_PATTERN = Pattern.compile("\\bintern(ship|s)?\\b");

    private final ProviderHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public GreenhouseJobAdapter(ProviderHttpClient httpClient, ObjectMapper objectMapper) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public AtsPlatform platform() {
        return AtsPlatform.GREENHOUSE;
    }

    @Override
    public AdapterResult collect(com.placementpilot.backend.job.collection.adapter.AdapterContext context) {
        long startNanos = System.nanoTime();
        if (!TENANT_PATTERN.matcher(context.tenantIdentifier()).matches()) {
            return AdapterResult.failure(CollectionErrorCategories.CONFIGURATION_INVALID, null, 0,
                    "Greenhouse board token has an invalid format.");
        }
        URI uri = URI.create(API_BASE + context.tenantIdentifier() + "/jobs?content=true");
        try {
            context.acquireRequestPermission();
            ProviderHttpClient.ProviderHttpResponse response = httpClient.get(uri, context.maxResponseBytes());
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            if (response.statusCode() == 429) {
                return AdapterResult.failure(CollectionErrorCategories.RATE_LIMITED, 429, durationMs,
                        "Greenhouse rate limit reached.");
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return AdapterResult.failure(CollectionErrorCategories.forHttpStatus(response.statusCode()),
                        response.statusCode(), durationMs, "Unexpected HTTP status from Greenhouse job board API.");
            }

            JsonNode root;
            try {
                root = objectMapper.readTree(response.body());
            } catch (Exception ex) {
                return AdapterResult.failure(CollectionErrorCategories.MALFORMED_RESPONSE, response.statusCode(),
                        durationMs, "Greenhouse response is not valid JSON.");
            }
            JsonNode jobs = root.get("jobs");
            if (jobs == null || !jobs.isArray()) {
                return AdapterResult.failure(CollectionErrorCategories.MALFORMED_RESPONSE, response.statusCode(),
                        durationMs, "Greenhouse response is missing the jobs array.");
            }

            List<RawJobPayload> payloads = new ArrayList<>();
            for (JsonNode job : jobs) {
                RawJobPayload payload = toPayload(job);
                if (payload != null) {
                    payloads.add(payload);
                }
            }
            log.info("Greenhouse source={} status={} raw={} accepted={} missingIdentity={}",
                    context.jobSource().getId(), response.statusCode(), jobs.size(), payloads.size(),
                    jobs.size() - payloads.size());
            return AdapterResult.success(payloads, response.statusCode(), durationMs);
        } catch (SocketTimeoutException ex) {
            return AdapterResult.failure(CollectionErrorCategories.TIMEOUT, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "Greenhouse request timed out.");
        } catch (com.placementpilot.backend.job.collection.http.ResponseTooLargeException ex) {
            return AdapterResult.failure(CollectionErrorCategories.RESPONSE_TOO_LARGE, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, ex.getMessage());
        } catch (SSLException ex) {
            return AdapterResult.failure(CollectionErrorCategories.TLS_ERROR, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "TLS failure contacting Greenhouse.");
        } catch (IOException ex) {
            log.warn("Greenhouse collection network failure: {}", ex.getMessage());
            return AdapterResult.failure(CollectionErrorCategories.NETWORK_ERROR, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "Network failure contacting Greenhouse.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return AdapterResult.failure(CollectionErrorCategories.INTERRUPTED, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "Collection interrupted.");
        }
    }

    /**
     * Converts one Greenhouse job post entry; returns null for entries missing required
     * identity fields (id/title) so a single malformed entry never fails the run.
     */
    private RawJobPayload toPayload(JsonNode job) {
        String externalId = AdapterSupport.textOrNull(job, "id");
        String title = AdapterSupport.textOrNull(job, "title");
        if (externalId == null || title == null) {
            return null;
        }
        String jobUrl = AdapterSupport.textOrNull(job, "absolute_url");
        if (jobUrl == null) {
            return null;
        }

        List<String> locationTexts = new ArrayList<>();
        String primaryLocation = AdapterSupport.textOrNull(job.path("location"), "name");
        if (primaryLocation != null) {
            locationTexts.add(primaryLocation);
        }
        JsonNode offices = job.get("offices");
        if (offices != null && offices.isArray()) {
            for (JsonNode office : offices) {
                String officeName = AdapterSupport.textOrNull(office, "name");
                if (officeName != null && !locationTexts.contains(officeName)) {
                    locationTexts.add(officeName);
                }
            }
        }

        return new RawJobPayload(
                externalId,
                title,
                decodeHtmlEntities(AdapterSupport.textOrNull(job, "content")),
                null,
                locationTexts,
                null,
                employmentHintFromMetadata(job.get("metadata")),
                AdapterSupport.firstTextOrNull(job.get("departments"), "name"),
                null,
                jobUrl,
                jobUrl,
                // The list endpoint exposes updated_at (last edit), not a publication date;
                // publication dates are never invented.
                null,
                job.toString());
    }

    /**
     * Greenhouse exposes employment type only via board-configured custom metadata fields;
     * detected by a metadata row whose name mentions employment type.
     */
    private String employmentHintFromMetadata(JsonNode metadata) {
        if (metadata == null || !metadata.isArray()) {
            return null;
        }
        for (JsonNode row : metadata) {
            String name = AdapterSupport.textOrNull(row, "name");
            String value = AdapterSupport.textOrNull(row, "value");
            if (name != null && value != null && name.toLowerCase().contains("employment")) {
                return mapEmployment(value);
            }
        }
        return null;
    }

    static String mapEmployment(String value) {
        if (value == null) {
            return null;
        }
        String lower = value.toLowerCase().replace('_', ' ');
        if (INTERN_WORD_PATTERN.matcher(lower).find()) {
            return "INTERNSHIP";
        }
        if (lower.contains("contract")) {
            return "CONTRACT";
        }
        if (lower.contains("temp")) {
            return "TEMPORARY";
        }
        if (lower.contains("part")) {
            return "PART_TIME";
        }
        if (lower.contains("full")) {
            return "FULL_TIME";
        }
        return null;
    }

    /**
     * The Greenhouse Job Board API returns the description HTML with HTML entities escaped
     * (e.g., {@code &lt;p&gt;}); decode once before sanitization.
     */
    static String decodeHtmlEntities(String input) {
        return com.placementpilot.backend.job.collection.normalization.HtmlEntities.decode(input);
    }
}
