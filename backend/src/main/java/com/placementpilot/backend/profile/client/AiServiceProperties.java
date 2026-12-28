package com.placementpilot.backend.profile.client;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;

/**
 * Configuration for internal backend-to-AI-service communication.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.ai-service")
public class AiServiceProperties {

    private String baseUrl = "http://127.0.0.1:8000";
    private String serviceKey = "";
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 15000;

    /**
     * Safe boolean check indicating whether a non-blank service key is configured.
     * Never exposes the key value.
     */
    public boolean isServiceKeyConfigured() {
        return serviceKey != null && !serviceKey.isBlank();
    }

    public String getTrimmedServiceKey() {
        return serviceKey == null ? "" : serviceKey.trim();
    }

    public String getNormalizedBaseUrl() {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "";
        }
        String trimmed = baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    public boolean isBaseUrlValid() {
        String normalized = getNormalizedBaseUrl();
        if (normalized.isEmpty()) {
            return false;
        }
        try {
            URI uri = URI.create(normalized);
            String scheme = uri.getScheme();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null
                    && !uri.getHost().isBlank();
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
