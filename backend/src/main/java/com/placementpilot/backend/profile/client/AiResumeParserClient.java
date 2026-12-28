package com.placementpilot.backend.profile.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.AiParseErrorPayload;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.AiParseSuccessPayload;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Internal HTTP client for calling {@code ai-service/POST /internal/v1/resume/parse}.
 * Sends only resume bytes and content type; never transmits user IDs, emails, or storage keys.
 */
@Component
public class AiResumeParserClient {

    private final RestClient restClient;
    private final AiServiceProperties properties;
    private final ObjectMapper objectMapper;

    @Autowired
    public AiResumeParserClient(
            RestClient.Builder restClientBuilder,
            AiServiceProperties properties,
            ObjectMapper objectMapper
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.getConnectTimeoutMs());
        requestFactory.setReadTimeout(properties.getReadTimeoutMs());
        this.restClient = restClientBuilder
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory)
                .build();
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public AiResumeParserClient(
            RestClient restClient,
            AiServiceProperties properties,
            ObjectMapper objectMapper
    ) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public AiParseResult parseResume(byte[] fileBytes, String safeFilename, String contentType) {
        if (!properties.isBaseUrlValid()) {
            return AiParseResult.failure("AI_SERVICE_INVALID_URL",
                    "Resume processing service URL is not configured properly.", null);
        }
        if (!properties.isServiceKeyConfigured()) {
            return AiParseResult.failure("AI_SERVICE_NOT_CONFIGURED",
                    "Resume processing is temporarily unavailable. Please try again shortly.", null);
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        ByteArrayResource fileResource = new ByteArrayResource(fileBytes) {
            @Override
            public String getFilename() {
                return safeFilename;
            }
        };
        body.add("file", fileResource);
        if (contentType != null && !contentType.isBlank()) {
            body.add("content_type", contentType);
        }

        try {
            AiParseSuccessPayload payload = restClient.post()
                    .uri("/internal/v1/resume/parse")
                    .header("X-Service-Key", properties.getTrimmedServiceKey())
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body)
                    .retrieve()
                    .body(AiParseSuccessPayload.class);

            if (payload == null) {
                return AiParseResult.failure("AI_SERVICE_EMPTY_RESPONSE",
                        "Resume processing returned an empty response. Please try again.", null);
            }
            return AiParseResult.success(payload);
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            AiParseErrorPayload parsedError = tryReadError(ex.getResponseBodyAsString());
            if (status == 401) {
                return AiParseResult.failure("AI_SERVICE_AUTH_MISSING",
                        "Resume processing authentication is missing. Please try again shortly.", null);
            }
            if (status == 403) {
                return AiParseResult.failure("AI_SERVICE_HTTP_403",
                        "Resume processing authentication failed. Please try again shortly.", null);
            }
            if (status == 503 && parsedError != null && "SERVICE_KEY_NOT_CONFIGURED".equals(parsedError.errorCode())) {
                return AiParseResult.failure("AI_SERVICE_NOT_CONFIGURED",
                        "Resume processing is temporarily unavailable. Please try again shortly.", null);
            }
            if (parsedError != null && parsedError.errorCode() != null) {
                return AiParseResult.failure(parsedError.errorCode(), parsedError.message(), parsedError.detectedFormat());
            }
            return AiParseResult.failure("AI_SERVICE_HTTP_" + status,
                    "Resume processing service rejected the request.", null);
        } catch (RestClientException ex) {
            if (isTimeout(ex)) {
                return AiParseResult.failure("AI_SERVICE_TIMEOUT",
                        "Resume processing timed out. Please try again shortly.", null);
            }
            return AiParseResult.failure("AI_SERVICE_UNAVAILABLE",
                    "Resume processing is temporarily unavailable. Please try again shortly.", null);
        }
    }

    private static boolean isTimeout(Throwable ex) {
        Throwable curr = ex;
        while (curr != null) {
            if (curr instanceof java.net.SocketTimeoutException
                    || curr instanceof java.util.concurrent.TimeoutException) {
                return true;
            }
            curr = curr.getCause();
        }
        return false;
    }

    private AiParseErrorPayload tryReadError(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(body, AiParseErrorPayload.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    public record AiParseResult(
            boolean succeeded,
            AiParseSuccessPayload payload,
            String errorCode,
            String errorSummary,
            String detectedFormat
    ) {
        public static AiParseResult success(AiParseSuccessPayload payload) {
            return new AiParseResult(true, payload, null, null, payload.detectedFormat());
        }

        public static AiParseResult failure(String errorCode, String errorSummary, String detectedFormat) {
            return new AiParseResult(false, null, errorCode, errorSummary, detectedFormat);
        }
    }
}
