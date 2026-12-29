package com.placementpilot.backend.job.collection.adapter.lever;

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
 * Lever Postings API adapter.
 * Endpoint (verified against https://github.com/lever/postings-api):
 * {@code GET https://api.lever.co/v0/postings/{site}?mode=json} with {@code skip}/{@code limit}
 * pagination. The site identifier is the verified {@code company_sources.ats_tenant_identifier}.
 */
@Component
public class LeverJobAdapter implements JobSourceAdapter {

    private static final Logger log = LoggerFactory.getLogger(LeverJobAdapter.class);
    static final String API_BASE = "https://api.lever.co/v0/postings/";
    private static final Pattern TENANT_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,200}");
    private static final Pattern INTERN_WORD_PATTERN = Pattern.compile("\\bintern(ship|s)?\\b");
    private static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 50;

    private final ProviderHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public LeverJobAdapter(ProviderHttpClient httpClient, ObjectMapper objectMapper) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public AtsPlatform platform() {
        return AtsPlatform.LEVER;
    }

    @Override
    public AdapterResult collect(AdapterContext context) {
        long startNanos = System.nanoTime();
        if (!TENANT_PATTERN.matcher(context.tenantIdentifier()).matches()) {
            return AdapterResult.failure(CollectionErrorCategories.CONFIGURATION_INVALID, null, 0,
                    "Lever site identifier has an invalid format.");
        }
        try {
            List<RawJobPayload> payloads = new ArrayList<>();
            int skip = 0;
            int lastHttpStatus = 200;
            long durationMs;
            for (int page = 0; page < MAX_PAGES; page++) {
                URI uri = URI.create(API_BASE + context.tenantIdentifier()
                        + "?mode=json&skip=" + skip + "&limit=" + PAGE_SIZE);
                context.acquireRequestPermission();
                ProviderHttpClient.ProviderHttpResponse response = httpClient.get(uri, context.maxResponseBytes());
                lastHttpStatus = response.statusCode();
                durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
                if (response.statusCode() == 429) {
                    // Treat a rate-limited page as a failed fetch so partial results are
                    // never mistaken for a complete listing.
                    return AdapterResult.failure(CollectionErrorCategories.RATE_LIMITED, 429, durationMs,
                            "Lever rate limit reached during pagination.");
                }
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    return AdapterResult.failure(CollectionErrorCategories.forHttpStatus(response.statusCode()),
                            response.statusCode(), durationMs, "Unexpected HTTP status from Lever postings API.");
                }

                JsonNode pageJobs = parsePage(response.body());
                if (pageJobs == null) {
                    return AdapterResult.failure(CollectionErrorCategories.MALFORMED_RESPONSE, response.statusCode(),
                            durationMs, "Lever response is not a JSON array of postings.");
                }
                for (JsonNode posting : pageJobs) {
                    RawJobPayload payload = toPayload(posting);
                    if (payload != null) {
                        payloads.add(payload);
                    }
                }
                if (pageJobs.size() < PAGE_SIZE) {
                    durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
                    return AdapterResult.success(payloads, lastHttpStatus, durationMs);
                }
                skip += PAGE_SIZE;
            }
            durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            log.warn("Lever pagination safety cap reached for site {}", context.tenantIdentifier());
            return AdapterResult.success(payloads, lastHttpStatus, durationMs);
        } catch (SocketTimeoutException ex) {
            return AdapterResult.failure(CollectionErrorCategories.TIMEOUT, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "Lever request timed out.");
        } catch (com.placementpilot.backend.job.collection.http.ResponseTooLargeException ex) {
            return AdapterResult.failure(CollectionErrorCategories.RESPONSE_TOO_LARGE, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, ex.getMessage());
        } catch (SSLException ex) {
            return AdapterResult.failure(CollectionErrorCategories.TLS_ERROR, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "TLS failure contacting Lever.");
        } catch (IOException ex) {
            log.warn("Lever collection network failure: {}", ex.getMessage());
            return AdapterResult.failure(CollectionErrorCategories.NETWORK_ERROR, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "Network failure contacting Lever.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return AdapterResult.failure(CollectionErrorCategories.INTERRUPTED, null,
                    (System.nanoTime() - startNanos) / 1_000_000L, "Collection interrupted.");
        }
    }

    private JsonNode parsePage(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            return root.isArray() ? root : null;
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * Converts one Lever posting; returns null for entries missing required identity fields
     * so a single malformed entry never fails the run.
     */
    private RawJobPayload toPayload(JsonNode posting) {
        String externalId = AdapterSupport.textOrNull(posting, "id");
        String title = AdapterSupport.textOrNull(posting, "text");
        if (externalId == null || title == null) {
            return null;
        }
        String hostedUrl = AdapterSupport.textOrNull(posting, "hostedUrl");
        if (hostedUrl == null) {
            return null;
        }
        String applyUrl = AdapterSupport.textOrNull(posting, "applyUrl");

        JsonNode categories = posting.get("categories");
        List<String> locationTexts = new ArrayList<>();
        String primaryLocation = AdapterSupport.textOrNull(categories, "location");
        if (primaryLocation != null) {
            locationTexts.add(primaryLocation);
        }
        if (categories != null && categories.has("allLocations") && categories.get("allLocations").isArray()) {
            for (JsonNode location : categories.get("allLocations")) {
                if (location.isTextual() && !location.asText().isBlank()) {
                    String value = location.asText().trim();
                    if (!locationTexts.contains(value)) {
                        locationTexts.add(value);
                    }
                }
            }
        }

        return new RawJobPayload(
                externalId,
                title,
                AdapterSupport.textOrNull(posting, "description"),
                AdapterSupport.textOrNull(posting, "descriptionPlain"),
                locationTexts,
                mapWorkplaceType(AdapterSupport.textOrNull(posting, "workplaceType")),
                mapCommitment(AdapterSupport.textOrNull(categories, "commitment")),
                AdapterSupport.textOrNull(categories, "department"),
                AdapterSupport.textOrNull(categories, "team"),
                hostedUrl,
                applyUrl,
                AdapterSupport.fromEpochMillisOrNull(posting, "createdAt"),
                posting.toString());
    }

    static String mapWorkplaceType(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.toLowerCase(Locale.ROOT).replace('_', '-')) {
            case "on-site", "onsite" -> "ONSITE";
            case "remote" -> "REMOTE";
            case "hybrid" -> "HYBRID";
            default -> null;
        };
    }

    static String mapCommitment(String value) {
        if (value == null) {
            return null;
        }
        String lower = value.toLowerCase(Locale.ROOT);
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
}
