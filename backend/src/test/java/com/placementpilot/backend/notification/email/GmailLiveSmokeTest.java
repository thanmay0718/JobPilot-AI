package com.placementpilot.backend.notification.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Base64;
import java.util.UUID;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** No Spring context, application configuration, database, queue or worker. */
class GmailLiveSmokeTest {
    // Deliberately restrict this tool to a single simple ASCII mailbox per header.
    private static final Pattern MAILBOX = Pattern.compile(
            "[A-Za-z0-9_+-]+(?:\\.[A-Za-z0-9_+-]+)*@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+");

    @Test
    @EnabledIfSystemProperty(named = "jobpilot.gmail.smoke", matches = "send-one")
    void sendOneLive() {
        if (System.getenv("CI") != null || !"GmailLiveSmokeTest#sendOneLive".equals(System.getProperty("test"))) {
            fail("Select only GmailLiveSmokeTest#sendOneLive locally. Live smoke is disabled in CI.");
        }
        GmailProperties config = new GmailProperties();
        config.setClientId(System.getenv("GMAIL_CLIENT_ID"));
        config.setClientSecret(System.getenv("GMAIL_CLIENT_SECRET"));
        config.setRefreshToken(System.getenv("GMAIL_REFRESH_TOKEN"));
        config.setSenderAddress(System.getenv("GMAIL_SENDER_ADDRESS"));
        config.validateForLiveMode();
        GmailOAuthTokenProvider oauth = new GmailOAuthTokenProvider(RestClient.builder(), config);
        GmailApiClient gmail = new GmailApiClient(RestClient.builder(), config, oauth);
        String tag = UUID.randomUUID().toString();
        System.out.println("JobPilot Gmail smoke reference " + tag);
        sendOnce(config, System.getenv("GMAIL_SMOKE_RECIPIENT"), gmail, tag);
        System.out.println("Gmail API accepted the message. Inbox receipt and worker processing are unverified.");
    }

    private static void sendOnce(GmailProperties config, String recipient, GmailApiClient gmail, String tag) {
        String sender = config.getSenderAddress();
        if (sender == null || recipient == null || !MAILBOX.matcher(sender).matches()
                || !MAILBOX.matcher(recipient).matches()) {
            throw new IllegalArgumentException("Set GMAIL_SENDER_ADDRESS and GMAIL_SMOKE_RECIPIENT to single plain addresses.");
        }
        String mime = String.join("\r\n",
                "From: JobPilot AI <" + sender + ">",
                "To: " + recipient,
                "Subject: [SYNTHETIC TEST] JobPilot Gmail smoke " + tag,
                "MIME-Version: 1.0",
                "Content-Type: text/plain; charset=US-ASCII", "",
                "Synthetic JobPilot AI test only. No real job opening or application.",
                "No action required. Test reference " + tag, "");
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(mime.getBytes(US_ASCII));
        GmailApiClient.GmailSendResult result = gmail.sendRawMessage(raw);
        if (result.outcome() != GmailApiClient.SendOutcome.ACCEPTED) {
            fail("Gmail acceptance unconfirmed (" + result.outcome() + ", " + result.errorCode()
                    + "). No retry. Check the reference before rerunning.");
        }
    }

    private final GmailProperties config = new GmailProperties();
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    private GmailApiClient offlineClient() {
        config.setClientId("mock-client");
        config.setClientSecret("mock-secret");
        config.setRefreshToken("mock-refresh");
        config.setSenderAddress("sender@example.test");
        RestClient http = builder.build();
        return new GmailApiClient(http, config, new GmailOAuthTokenProvider(http, config));
    }

    private void expectRefresh() {
        server.expect(requestTo(config.getTokenUrl())).andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=refresh_token")))
                .andRespond(withSuccess("{\"access_token\":\"mock-token\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
    }

    @Test
    void refreshesAndSubmitsExactlyOneSyntheticMessageOffline() {
        expectRefresh();
        server.expect(requestTo(config.getSendUrl())).andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer mock-token"))
                .andExpect(request -> {
                    byte[] body = ((MockClientHttpRequest) request).getBodyAsBytes();
                    String raw = new ObjectMapper().readTree(body).required("raw").asText();
                    String mime = new String(Base64.getUrlDecoder().decode(raw), US_ASCII);
                    assertThat(mime).containsOnlyOnce("\r\nTo: recipient@example.test\r\n")
                            .contains("Subject: [SYNTHETIC TEST]", "\r\n\r\nSynthetic JobPilot")
                            .doesNotContainIgnoringCase("cc:");
                }).andRespond(withSuccess("{\"id\":\"mock-id\"}", MediaType.APPLICATION_JSON));
        sendOnce(config, "recipient@example.test", offlineClient(), "offline");
        server.verify();
    }

    @Test
    void rejectsMultipleRecipientsAndHeaderInjectionBeforeOAuth() {
        GmailApiClient gmail = offlineClient();
        for (String target : new String[]{null, "", "a@example.test,b@example.test", "a@example.test\r\nBcc: b@example.test"}) {
            assertThatIllegalArgumentException().isThrownBy(() -> sendOnce(config, target, gmail, "offline"));
        }
        server.verify();
    }

    @Test
    void ambiguousSubmissionFailsWithoutRetryOrProviderBody() {
        GmailApiClient gmail = offlineClient();
        expectRefresh();
        server.expect(requestTo(config.getSendUrl()))
                .andRespond(withSuccess("{\"detail\":\"private body\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> sendOnce(config, "recipient@example.test", gmail, "offline"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("AMBIGUOUS_OUTCOME")
                .hasMessageNotContaining("private body");
        server.verify();
    }
}
