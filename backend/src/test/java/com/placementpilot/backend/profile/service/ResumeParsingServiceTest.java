package com.placementpilot.backend.profile.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.profile.client.AiResumeParserClient;
import com.placementpilot.backend.profile.client.AiResumeParserClient.AiParseResult;
import com.placementpilot.backend.profile.client.AiServiceProperties;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.AiParseSuccessPayload;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedEducationDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedExperienceDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedProjectDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedResumeDataDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedSkillDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ResumeParseResponse;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseResult;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.repository.ResumeParseResultRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.storage.ResumeStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ResumeParsingServiceTest {

    private ResumeRepository resumeRepository;
    private ResumeParseResultRepository parseResultRepository;
    private ResumeStorageService storageService;
    private AiResumeParserClient aiClient;
    private ObjectMapper objectMapper;
    private ResumeParsingService service;

    @BeforeEach
    void setUp() {
        resumeRepository = mock(ResumeRepository.class);
        parseResultRepository = mock(ResumeParseResultRepository.class);
        storageService = mock(ResumeStorageService.class);
        aiClient = mock(AiResumeParserClient.class);
        objectMapper = new ObjectMapper().findAndRegisterModules();
        service = new ResumeParsingService(
                resumeRepository,
                parseResultRepository,
                storageService,
                aiClient,
                objectMapper,
                5 * 1024 * 1024L
        );
    }

    @Test
    void parseOwnedResumePersistsStructuredResultWithoutTouchingStorageFile() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID resumeId = UUID.randomUUID();
        Resume resume = sampleResume(resumeId, "application/pdf", "user/key.pdf");

        when(resumeRepository.findByIdAndUserId(resumeId, userId)).thenReturn(Optional.of(resume));
        when(storageService.load("user/key.pdf")).thenReturn(new ByteArrayInputStream("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII)));
        when(parseResultRepository.findByResumeId(resumeId)).thenReturn(Optional.empty());
        when(parseResultRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(resumeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ParsedResumeDataDto data = new ParsedResumeDataDto(
                List.of(new ParsedSkillDto("Java", "java", "HIGH", "CONFIRMED")),
                List.of(new ParsedEducationDto("NIT", "B.Tech", "CSE", "2021-08-01", "2025-05-31", false, "8.9", "HIGH", List.of())),
                List.of(new ParsedExperienceDto("Acme", "Intern", "INTERNSHIP", null, "2024-05-01", "2024-07-31", false, 3, "Built APIs", "HIGH", List.of())),
                3,
                "COMPUTED",
                List.of(new ParsedProjectDto("Pilot", "Job parser", List.of("Java"), null, null, "MEDIUM", List.of()))
        );
        when(aiClient.parseResume(any(), any(), any()))
                .thenReturn(AiParseResult.success(new AiParseSuccessPayload("1.0.0", "PDF", "HIGH", List.of(), data)));

        ResumeParseResponse response = service.parseOwnedResume(userId, resumeId);

        assertThat(response.parseStatus()).isEqualTo(ResumeParseStatus.PARSED);
        assertThat(response.overallConfidence()).isEqualTo("HIGH");
        assertThat(response.parsedData().totalExperienceMonths()).isEqualTo(3);
        assertThat(resume.getParseStatus()).isEqualTo(ResumeParseStatus.PARSED);
        verify(storageService, never()).delete(any());
    }

    @Test
    void legacyDocRecordsUnsupportedFormatFailureWithoutCallingAiClient() {
        UUID userId = UUID.randomUUID();
        UUID resumeId = UUID.randomUUID();
        Resume resume = sampleResume(resumeId, "application/msword", "user/legacy.doc");

        when(resumeRepository.findByIdAndUserId(resumeId, userId)).thenReturn(Optional.of(resume));
        when(parseResultRepository.findByResumeId(resumeId)).thenReturn(Optional.empty());
        when(parseResultRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(resumeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ResumeParseResponse response = service.parseOwnedResume(userId, resumeId);

        assertThat(response.parseStatus()).isEqualTo(ResumeParseStatus.FAILED);
        assertThat(response.errorCode()).isEqualTo("UNSUPPORTED_FORMAT_FOR_PARSING");
        assertThat(resume.getParseStatus()).isEqualTo(ResumeParseStatus.FAILED);
        verify(aiClient, never()).parseResume(any(), any(), any());
    }

    @Test
    void aiServiceFailurePreservesResumeMetadataAndRecordsFailedStatus() throws IOException {
        UUID userId = UUID.randomUUID();
        UUID resumeId = UUID.randomUUID();
        Resume resume = sampleResume(resumeId, "application/pdf", "user/key.pdf");

        when(resumeRepository.findByIdAndUserId(resumeId, userId)).thenReturn(Optional.of(resume));
        when(storageService.load("user/key.pdf")).thenReturn(new ByteArrayInputStream("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII)));
        when(parseResultRepository.findByResumeId(resumeId)).thenReturn(Optional.empty());
        when(parseResultRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(resumeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(aiClient.parseResume(any(), any(), any()))
                .thenReturn(AiParseResult.failure("AI_SERVICE_UNAVAILABLE", "AI service unavailable.", null));

        ResumeParseResponse response = service.parseOwnedResume(userId, resumeId);

        assertThat(response.parseStatus()).isEqualTo(ResumeParseStatus.FAILED);
        assertThat(response.errorCode()).isEqualTo("AI_SERVICE_UNAVAILABLE");
        assertThat(resume.getStorageKey()).isEqualTo("user/key.pdf");
    }

    @Test
    void crossUserAccessIsRejectedWithNotFound() {
        UUID ownerId = UUID.randomUUID();
        UUID otherUserId = UUID.randomUUID();
        UUID resumeId = UUID.randomUUID();

        when(resumeRepository.findByIdAndUserId(resumeId, otherUserId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.parseOwnedResume(otherUserId, resumeId))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getParsedResult(otherUserId, resumeId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aiClientSendsServiceKeyAndParsesSuccessAndErrorPayloads() {
        AiServiceProperties props = new AiServiceProperties();
        props.setBaseUrl("http://localhost:8000");
        props.setServiceKey("local-test-key");

        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8000");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        AiResumeParserClient client = new AiResumeParserClient(builder.build(), props, objectMapper);

        server.expect(requestTo("http://localhost:8000/internal/v1/resume/parse"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Service-Key", "local-test-key"))
                .andRespond(withSuccess("""
                        {
                          "parserVersion": "1.0.0",
                          "detectedFormat": "PDF",
                          "overallConfidence": "MEDIUM",
                          "warnings": ["No projects section detected."],
                          "parsedData": {
                            "skills": [],
                            "educations": [],
                            "experiences": [],
                            "totalExperienceMonths": null,
                            "experienceDurationStatus": "UNKNOWN",
                            "projects": []
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        AiParseResult ok = client.parseResume("%PDF-1.4".getBytes(StandardCharsets.US_ASCII), "resume.pdf", "application/pdf");
        assertThat(ok.succeeded()).isTrue();
        assertThat(ok.payload().overallConfidence()).isEqualTo("MEDIUM");
        server.verify();

        server.reset();
        server.expect(requestTo("http://localhost:8000/internal/v1/resume/parse"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"errorCode":"MALFORMED_DOCUMENT","message":"Corrupt PDF","detectedFormat":"PDF"}
                                """));

        AiParseResult err = client.parseResume("bad".getBytes(StandardCharsets.US_ASCII), "resume.pdf", "application/pdf");
        assertThat(err.succeeded()).isFalse();
        assertThat(err.errorCode()).isEqualTo("MALFORMED_DOCUMENT");
        server.verify();
    }

    private static Resume sampleResume(UUID id, String contentType, String storageKey) {
        Resume resume = new Resume();
        resume.setId(id);
        resume.setFileName("resume.pdf");
        resume.setContentType(contentType);
        resume.setFileSizeBytes(1024L);
        resume.setStorageProvider(ResumeStorageProvider.LOCAL);
        resume.setStorageKey(storageKey);
        resume.setChecksumSha256("a".repeat(64));
        resume.setParseStatus(ResumeParseStatus.PENDING);
        return resume;
    }
}
