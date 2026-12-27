package com.placementpilot.backend.notification.email;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe OAuth 2.0 access-token manager using a refresh token grant.
 * Never logs or exposes credentials, refresh tokens, access tokens, or raw provider bodies.
 */
@Component
public class GmailOAuthTokenProvider {

    private static final long EXPIRY_SAFETY_SECONDS = 60L;

    private final GmailProperties properties;
    private final RestClient restClient;
    private final ReentrantLock refreshLock = new ReentrantLock();

    private volatile CachedToken cachedToken;

    @Autowired
    public GmailOAuthTokenProvider(RestClient.Builder builder, GmailProperties properties) {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(properties.getConnectTimeoutMs());
        rf.setReadTimeout(properties.getReadTimeoutMs());
        this.restClient = builder.requestFactory(rf).build();
        this.properties = properties;
    }

    public GmailOAuthTokenProvider(RestClient restClient, GmailProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    public String getAccessToken() {
        return getAccessToken(Instant.now());
    }

    public String getAccessToken(Instant now) {
        CachedToken current = cachedToken;
        if (current != null && current.expiresAt().isAfter(now)) {
            return current.token();
        }

        refreshLock.lock();
        try {
            current = cachedToken;
            if (current != null && current.expiresAt().isAfter(now)) {
                return current.token();
            }
            return refreshLocked(now);
        } finally {
            refreshLock.unlock();
        }
    }

    public void invalidateCache() {
        cachedToken = null;
    }

    private String refreshLocked(Instant now) {
        properties.validateForLiveMode();

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", properties.getClientId());
        form.add("client_secret", properties.getClientSecret());
        form.add("refresh_token", properties.getRefreshToken());
        form.add("grant_type", "refresh_token");

        try {
            TokenResponse resp = restClient.post()
                    .uri(properties.getTokenUrl())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(TokenResponse.class);

            if (resp == null || resp.accessToken() == null || resp.accessToken().isBlank()) {
                throw new GmailAuthException("OAUTH_EMPTY_TOKEN", "OAuth token endpoint returned an empty access token.");
            }
            long expiresIn = resp.expiresIn() != null && resp.expiresIn() > EXPIRY_SAFETY_SECONDS
                    ? resp.expiresIn() - EXPIRY_SAFETY_SECONDS
                    : 300L;
            cachedToken = new CachedToken(resp.accessToken(), now.plusSeconds(expiresIn));
            return resp.accessToken();
        } catch (RestClientResponseException ex) {
            int code = ex.getStatusCode().value();
            if (code == 400 || code == 401) {
                throw new GmailAuthException("OAUTH_INVALID_GRANT",
                        "OAuth refresh token or client credentials were rejected by Google (HTTP " + code + ").");
            }
            throw new GmailAuthException("OAUTH_HTTP_" + code,
                    "OAuth token endpoint returned HTTP " + code + ".");
        } catch (RestClientException ex) {
            throw new GmailAuthException("OAUTH_UNAVAILABLE", "OAuth token endpoint is unreachable.");
        }
    }

    private record CachedToken(String token, Instant expiresAt) {
    }

    private record TokenResponse(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("expires_in") Long expiresIn,
            @JsonProperty("token_type") String tokenType
    ) {
    }

    public static class GmailAuthException extends RuntimeException {
        private final String errorCode;

        public GmailAuthException(String errorCode, String message) {
            super(message);
            this.errorCode = errorCode;
        }

        public String getErrorCode() {
            return errorCode;
        }
    }
}
