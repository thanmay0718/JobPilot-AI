package com.placementpilot.backend.notification.email;

import com.placementpilot.backend.notification.email.GmailOAuthTokenProvider.GmailAuthException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GmailOAuthTokenProviderTest {

    private GmailProperties props;
    private MockRestServiceServer server;
    private GmailOAuthTokenProvider provider;

    @BeforeEach
    void setUp() {
        props = new GmailProperties();
        props.setClientId("synthetic-client-id");
        props.setClientSecret("synthetic-client-secret");
        props.setRefreshToken("synthetic-refresh-token");
        props.setSenderAddress("alerts@jobpilot.local");
        props.setTokenUrl("https://oauth2.googleapis.com/token");

        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new GmailOAuthTokenProvider(builder.build(), props);
    }

    @Test
    void cachesTokenAndRefreshesOnlyAfterExpiry() {
        server.expect(once(), requestTo("https://oauth2.googleapis.com/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"tok-1\",\"expires_in\":3600,\"token_type\":\"Bearer\"}",
                        MediaType.APPLICATION_JSON));

        Instant t0 = Instant.parse("2026-12-27T10:00:00Z");
        assertThat(provider.getAccessToken(t0)).isEqualTo("tok-1");
        assertThat(provider.getAccessToken(t0.plusSeconds(60))).isEqualTo("tok-1");
        server.verify();

        server.reset();
        server.expect(once(), requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(withSuccess("{\"access_token\":\"tok-2\",\"expires_in\":3600,\"token_type\":\"Bearer\"}",
                        MediaType.APPLICATION_JSON));
        assertThat(provider.getAccessToken(t0.plusSeconds(4000))).isEqualTo("tok-2");
        server.verify();
    }

    @Test
    void invalidRefreshTokenDoesNotLeakSecrets() {
        server.expect(once(), requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .body("{\"error\":\"invalid_grant\",\"details\":\"synthetic-client-secret\"}")
                        .contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(provider::getAccessToken)
                .isInstanceOf(GmailAuthException.class)
                .hasMessageNotContaining("synthetic-client-secret")
                .hasMessageNotContaining("synthetic-refresh-token");
        server.verify();
    }

    @Test
    void concurrentRefreshExecutesSingleTokenExchange() throws Exception {
        server.expect(once(), requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(withSuccess("{\"access_token\":\"tok-shared\",\"expires_in\":3600,\"token_type\":\"Bearer\"}",
                        MediaType.APPLICATION_JSON));

        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<Callable<String>> tasks = List.of(
                provider::getAccessToken, provider::getAccessToken,
                provider::getAccessToken, provider::getAccessToken
        );
        List<Future<String>> results = pool.invokeAll(tasks);
        for (Future<String> f : results) {
            assertThat(f.get()).isEqualTo("tok-shared");
        }
        pool.shutdownNow();
        server.verify();
    }

    @Test
    void liveModeRejectsMissingCredentials() {
        GmailProperties empty = new GmailProperties();
        assertThatThrownBy(empty::validateForLiveMode)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("clientId")
                .hasMessageContaining("refreshToken");
    }
}
