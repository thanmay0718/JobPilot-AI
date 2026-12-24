package com.placementpilot.backend.profile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.profile.client.AiResumeParserClient;
import com.placementpilot.backend.profile.client.AiResumeParserClient.AiParseResult;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.AiParseSuccessPayload;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedEducationDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedExperienceDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedResumeDataDto;
import com.placementpilot.backend.profile.dto.ResumeParseDtos.ParsedSkillDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ResumeParsingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AiResumeParserClient aiResumeParserClient;

    @Test
    void parseAndRetrieveRespectOwnershipAndDoNotOverwriteCandidateEducation() throws Exception {
        String tokenA = registerAndLogin("parse-a-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com");
        String tokenB = registerAndLogin("parse-b-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com");

        // Candidate A enters manual education
        mockMvc.perform(post("/api/v1/profile/education")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "institutionName": "Candidate Entered College",
                                  "degree": "B.Tech",
                                  "fieldOfStudy": "Information Technology",
                                  "startDate": "2021-08-01",
                                  "endDate": "2025-05-31",
                                  "isCurrent": false,
                                  "gradeValue": 9.1,
                                  "gradeScale": "CGPA_10"
                                }
                                """))
                .andExpect(status().isCreated());

        byte[] pdfBytes = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile file = new MockMultipartFile("file", "synthetic.pdf", "application/pdf", pdfBytes);

        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/profile/resume")
                        .file(file)
                        .param("primary", "true")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isCreated())
                .andReturn();
        String resumeId = objectMapper.readTree(uploadRes.getResponse().getContentAsString()).get("id").asText();

        ParsedResumeDataDto parsedData = new ParsedResumeDataDto(
                List.of(new ParsedSkillDto("Java", "java", "HIGH", "CONFIRMED")),
                List.of(new ParsedEducationDto("Parsed Other University", "M.Tech", "AI", null, null, null, null, "MEDIUM", List.of("startDate"))),
                List.of(new ParsedExperienceDto("DemoOrg", "SDE Intern", "INTERNSHIP", null, "2024-05-01", "2024-07-31", false, 3, "Built APIs", "HIGH", List.of())),
                3,
                "COMPUTED",
                List.of()
        );
        when(aiResumeParserClient.parseResume(any(), any(), any()))
                .thenReturn(AiParseResult.success(new AiParseSuccessPayload("1.0.0", "PDF", "HIGH", List.of(), parsedData)));

        // Unauthenticated rejected
        mockMvc.perform(post("/api/v1/profile/resume/{id}/parse", resumeId))
                .andExpect(status().isUnauthorized());

        // Owner parses and retrieves
        mockMvc.perform(post("/api/v1/profile/resume/{id}/parse", resumeId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parseStatus").value("PARSED"))
                .andExpect(jsonPath("$.parsedData.totalExperienceMonths").value(3))
                .andExpect(jsonPath("$.parsedData.skills[0].name").value("Java"));

        mockMvc.perform(get("/api/v1/profile/resume/{id}/parsed", resumeId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parseStatus").value("PARSED"));

        // Cross-user access denied (404)
        mockMvc.perform(post("/api/v1/profile/resume/{id}/parse", resumeId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/profile/resume/{id}/parsed", resumeId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // Candidate-entered education remains untouched
        MvcResult eduRes = mockMvc.perform(get("/api/v1/profile/education")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode eduArray = objectMapper.readTree(eduRes.getResponse().getContentAsString());
        assertThat(eduArray).hasSize(1);
        assertThat(eduArray.get(0).get("institutionName").asText()).isEqualTo("Candidate Entered College");
    }

    private String registerAndLogin(String email) throws Exception {
        String body = """
                {
                  "email": "%s",
                  "password": "Password@123",
                  "firstName": "Test",
                  "lastName": "Candidate"
                }
                """.formatted(email);
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(reg.getResponse().getContentAsString()).get("accessToken").asText();
    }
}
