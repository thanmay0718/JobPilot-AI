package com.placementpilot.backend.matching;

import com.placementpilot.backend.matching.client.AiMatchingClient;
import com.placementpilot.backend.matching.client.AiMatchingClient.AiMatchResult;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchCandidateInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchJobInput;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScoreRequest;
import com.placementpilot.backend.profile.client.AiServiceProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AiMatchingClientTest {

    private AiMatchScoreRequest sampleRequest() {
        return new AiMatchScoreRequest(
                new AiMatchCandidateInput(
                        List.of("Java", "Spring Boot"),
                        12,
                        "ESTIMATED",
                        "HIGH",
                        2025,
                        List.of("JAVA_BACKEND_DEVELOPER"),
                        List.of("Bengaluru"),
                        "ANY",
                        true
                ),
                new AiMatchJobInput(
                        "Java Backend Developer",
                        "JAVA_BACKEND_DEVELOPER",
                        List.of("Java", "Spring Boot"),
                        List.of("Docker"),
                        0.0,
                        2.0,
                        2024,
                        2026,
                        "HYBRID",
                        List.of()
                )
        );
    }

    @Test
    void returnsFailureWhenServiceKeyMissing() {
        AiServiceProperties props = new AiServiceProperties();
        props.setBaseUrl("http://localhost:8000");
        props.setServiceKey("");

        AiMatchingClient client = new AiMatchingClient(RestClient.builder().build(), props);
        AiMatchResult result = client.scoreMatch(sampleRequest());

        assertThat(result.succeeded()).isFalse();
        assertThat(result.errorCode()).isEqualTo("AI_SERVICE_NOT_CONFIGURED");
    }

    @Test
    void sendsServiceKeyAndParsesSuccessPayload() {
        AiServiceProperties props = new AiServiceProperties();
        props.setBaseUrl("http://localhost:8000");
        props.setServiceKey("test-key");

        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        String responseJson = """
                {
                  "algorithmVersion": "v1.0.0-deterministic",
                  "matchScore": 87.50,
                  "skillMatchScore": 80.00,
                  "roleRelevanceScore": 100.00,
                  "dataCompletenessScore": 100.00,
                  "confidenceLevel": "HIGH",
                  "experienceFit": "MATCHED",
                  "locationFit": "UNKNOWN",
                  "workModeFit": "MATCHED",
                  "graduationFit": "MATCHED",
                  "skills": {
                    "matchedRequired": ["Java", "Spring Boot"],
                    "missingRequired": [],
                    "matchedPreferred": [],
                    "missingPreferred": ["Docker"]
                  },
                  "factors": [],
                  "unknownData": [],
                  "summary": "Score 87.50/100 (HIGH confidence).",
                  "matchedSkillsSummary": "Required matched: Java, Spring Boot",
                  "missingSkillsSummary": "Preferred not found: Docker",
                  "eligibilityNotes": "Experience fit: MATCHED"
                }
                """;

        server.expect(requestTo("http://localhost:8000/internal/v1/match/score"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Service-Key", "test-key"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        AiMatchingClient client = new AiMatchingClient(builder.build(), props);
        AiMatchResult result = client.scoreMatch(sampleRequest());

        assertThat(result.succeeded()).isTrue();
        assertThat(result.payload().algorithmVersion()).isEqualTo("v1.0.0-deterministic");
        assertThat(result.payload().matchScore()).isEqualByComparingTo("87.50");
        assertThat(result.payload().confidenceLevel()).isEqualTo("HIGH");
        server.verify();
    }

    @Test
    void handlesHttpErrorGracefully() {
        AiServiceProperties props = new AiServiceProperties();
        props.setBaseUrl("http://localhost:8000");
        props.setServiceKey("test-key");

        RestClient.Builder builder = RestClient.builder().baseUrl(props.getBaseUrl());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo("http://localhost:8000/internal/v1/match/score"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        AiMatchingClient client = new AiMatchingClient(builder.build(), props);
        AiMatchResult result = client.scoreMatch(sampleRequest());

        assertThat(result.succeeded()).isFalse();
        assertThat(result.errorCode()).isEqualTo("AI_SERVICE_HTTP_401");
        server.verify();
    }
}
