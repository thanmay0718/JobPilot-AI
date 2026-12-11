package com.placementpilot.backend.job.collection.http;

import java.io.IOException;
import java.net.URI;

/**
 * Seam for outbound provider API fetches. Implementations must enforce SSRF-safe
 * connection handling (validated and pinned destinations), connect/read timeouts,
 * and bounded response reads.
 */
public interface ProviderHttpClient {

    ProviderHttpResponse get(URI uri, int maxResponseBytes) throws IOException, InterruptedException;

    record ProviderHttpResponse(int statusCode, String body, long durationMs) {
    }
}
