package com.placementpilot.backend.notification.email;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.placementpilot.backend.notification.email.GmailOAuthTokenProvider.GmailAuthException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Map;

/**
 * Gmail API adapter calling {@code users.messages.send} with OAuth 2.0 Bearer auth.
 * Never logs tokens, recipients, or raw MIME payloads.
 */
@Component
public class GmailApiClient {

    private final GmailProperties properties;
    private final GmailOAuthTokenProvider tokenProvider;
    private final RestClient restClient;

    @Autowired
    public GmailApiClient(
            RestClient.Builder builder,
            GmailProperties properties,
            GmailOAuthTokenProvider tokenProvider
    ) {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(properties.getConnectTimeoutMs());
        rf.setReadTimeout(properties.getReadTimeoutMs());
        this.restClient = builder.requestFactory(rf).build();
        this.properties = properties;
        this.tokenProvider = tokenProvider;
    }

    public GmailApiClient(
            RestClient restClient,
            GmailProperties properties,
            GmailOAuthTokenProvider tokenProvider
    ) {
        this.restClient = restClient;
        this.properties = properties;
        this.tokenProvider = tokenProvider;
    }

    public GmailSendResult sendRawMessage(String base64UrlRawMime) {
        String accessToken;
        try {
            accessToken = tokenProvider.getAccessToken();
        } catch (GmailAuthException ex) {
            boolean retryable = "OAUTH_UNAVAILABLE".equals(ex.getErrorCode());
            return new GmailSendResult(
                    retryable ? SendOutcome.RETRYABLE_FAILURE : SendOutcome.AUTH_FAILURE,
                    null, ex.getErrorCode(), ex.getMessage(), null
            );
        }

        try {
            GmailMessageResponse resp = restClient.post()
                    .uri(properties.getSendUrl())
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("raw", base64UrlRawMime))
                    .retrieve()
                    .body(GmailMessageResponse.class);

            if (resp == null || resp.id() == null || resp.id().isBlank()) {
                return new GmailSendResult(
                        SendOutcome.AMBIGUOUS_OUTCOME, null,
                        "GMAIL_EMPTY_RESPONSE",
                        "Gmail API returned empty response after submission; outcome is ambiguous.",
                        null
                );
            }
            return new GmailSendResult(SendOutcome.ACCEPTED, resp.id(), null, null, null);
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            Long retryAfter = parseRetryAfterSeconds(ex);
            if (code == 401) {
                tokenProvider.invalidateCache();
                return new GmailSendResult(SendOutcome.AUTH_FAILURE, null, "GMAIL_HTTP_401",
                        "Gmail API rejected OAuth access token (HTTP 401).", retryAfter);
            }
            if (code == 429) {
                return new GmailSendResult(SendOutcome.RATE_LIMITED, null, "GMAIL_RATE_LIMITED",
                        "Gmail API rate limit or quota exceeded (HTTP 429).", retryAfter);
            }
            if (code >= 500) {
                return new GmailSendResult(SendOutcome.RETRYABLE_FAILURE, null, "GMAIL_HTTP_" + code,
                        "Gmail API temporary server error (HTTP " + code + ").", retryAfter);
            }
            return new GmailSendResult(SendOutcome.PERMANENT_FAILURE, null, "GMAIL_HTTP_" + code,
                    "Gmail API rejected the message request (HTTP " + code + ").", null);
        } catch (ResourceAccessException ex) {
            if (isDefinitePreSubmitFailure(ex)) {
                return new GmailSendResult(SendOutcome.RETRYABLE_FAILURE, null, "GMAIL_CONNECT_ERROR",
                        "Could not connect to Gmail API before message submission.", null);
            }
            return new GmailSendResult(SendOutcome.AMBIGUOUS_OUTCOME, null, "GMAIL_TIMEOUT_AFTER_SUBMIT",
                    "Network timeout during Gmail API submission; message may have been accepted.", null);
        } catch (RestClientException ex) {
            return new GmailSendResult(SendOutcome.AMBIGUOUS_OUTCOME, null, "GMAIL_CLIENT_ERROR",
                    "Ambiguous error communicating with Gmail API.", null);
        }
    }

    private static boolean isDefinitePreSubmitFailure(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof ConnectException || cur instanceof UnknownHostException) {
                return true;
            }
            if (cur instanceof SocketTimeoutException) {
                return false;
            }
            cur = cur.getCause();
        }
        return false;
    }

    private static Long parseRetryAfterSeconds(RestClientResponseException ex) {
        if (ex.getResponseHeaders() == null) {
            return null;
        }
        String raw = ex.getResponseHeaders().getFirst("Retry-After");
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Math.max(1L, Long.parseLong(raw.trim()));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record GmailMessageResponse(String id) {
    }

    public enum SendOutcome {
        ACCEPTED,
        RETRYABLE_FAILURE,
        RATE_LIMITED,
        AUTH_FAILURE,
        PERMANENT_FAILURE,
        AMBIGUOUS_OUTCOME
    }

    public record GmailSendResult(
            SendOutcome outcome,
            String providerMessageId,
            String errorCode,
            String errorMessage,
            Long retryAfterSeconds
    ) {
    }
}
