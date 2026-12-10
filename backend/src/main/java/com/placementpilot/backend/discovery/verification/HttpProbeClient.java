package com.placementpilot.backend.discovery.verification;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;

/**
 * Abstraction for outbound HTTP verification probes pinned to a pre-validated IP address.
 */
public interface HttpProbeClient {

    ProbeResponse get(URI uri, InetAddress pinnedAddress, int maxBodyBytes) throws IOException, InterruptedException;

    record ProbeResponse(
            int statusCode,
            String locationHeader,
            String contentType,
            String bodySnippet,
            long durationMs
    ) {
    }
}
