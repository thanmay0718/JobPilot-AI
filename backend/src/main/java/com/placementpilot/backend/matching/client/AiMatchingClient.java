package com.placementpilot.backend.matching.client;

import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScorePayload;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScoreRequest;
import com.placementpilot.backend.profile.client.AiServiceProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Internal HTTP client for calling {@code ai-service/POST /internal/v1/match/score}.
 * Sends only minimum structured candidate and job attributes; never transmits user IDs,
 * emails, raw resume text, or storage keys.
 */
@Component
public class AiMatchingClient {

    private final RestClient restClient;
    private final AiServiceProperties properties;

    @Autowired
    public AiMatchingClient(
            RestClient.Builder restClientBuilder,
            AiServiceProperties properties
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getConnectTimeoutMs());
        requestFactory.setReadTimeout(properties.getReadTimeoutMs());
        this.restClient = restClientBuilder
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory)
                .build();
        this.properties = properties;
    }

    public AiMatchingClient(RestClient restClient, AiServiceProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    public AiMatchResult scoreMatch(AiMatchScoreRequest request) {
        if (properties.getServiceKey() == null || properties.getServiceKey().isBlank()) {
            return AiMatchResult.failure("AI_SERVICE_NOT_CONFIGURED", "AI service key is not configured.");
        }

        try {
            AiMatchScorePayload payload = restClient.post()
                    .uri("/internal/v1/match/score")
                    .header("X-Service-Key", properties.getServiceKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(AiMatchScorePayload.class);

            if (payload == null) {
                return AiMatchResult.failure("AI_SERVICE_EMPTY_RESPONSE", "AI matching service returned an empty response.");
            }
            return AiMatchResult.success(payload);
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            boolean retryable = code == 429 || code >= 500;
            return AiMatchResult.failure(
                    "AI_SERVICE_HTTP_" + code,
                    "AI matching service rejected the request.",
                    retryable
            );
        } catch (RestClientException ex) {
            return AiMatchResult.failure(
                    "AI_SERVICE_UNAVAILABLE",
                    "AI matching service is currently unavailable.",
                    true
            );
        }
    }

    public record AiMatchResult(
            boolean succeeded,
            AiMatchScorePayload payload,
            String errorCode,
            String errorSummary,
            boolean retryable
    ) {
        public static AiMatchResult success(AiMatchScorePayload payload) {
            return new AiMatchResult(true, payload, null, null, false);
        }

        public static AiMatchResult failure(String errorCode, String errorSummary) {
            return new AiMatchResult(false, null, errorCode, errorSummary, false);
        }

        public static AiMatchResult failure(String errorCode, String errorSummary, boolean retryable) {
            return new AiMatchResult(false, null, errorCode, errorSummary, retryable);
        }
    }
}
