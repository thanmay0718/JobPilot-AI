package com.placementpilot.backend.matching;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobSkill;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.SkillRequirementType;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSkillRepository;
import com.placementpilot.backend.matching.client.AiMatchingClient;
import com.placementpilot.backend.matching.client.AiMatchingClient.AiMatchResult;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScorePayload;
import com.placementpilot.backend.matching.dto.MatchDtos.FactorResultDto;
import com.placementpilot.backend.matching.dto.MatchDtos.SkillComparisonDto;
import com.placementpilot.backend.matching.service.JobMatchingService;
import com.placementpilot.backend.skill.entity.Skill;
import com.placementpilot.backend.skill.entity.SkillCategory;
import com.placementpilot.backend.skill.repository.SkillRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class JobMatchingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobLocationRepository jobLocationRepository;

    @Autowired
    private JobSkillRepository jobSkillRepository;

    @Autowired
    private SkillRepository skillRepository;

    @Autowired
    private JobMatchingService jobMatchingService;

    @MockitoBean
    private AiMatchingClient aiMatchingClient;

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        mockMvc.perform(get("/api/v1/matches"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/matches/jobs/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void matchHistoryStaleHandlingAndCrossUserIsolation() throws Exception {
        String tokenA = registerAndLogin("match-a-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com");
        String tokenB = registerAndLogin("match-b-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com");
        Job job = seedActiveJob();

        when(aiMatchingClient.scoreMatch(any()))
                .thenReturn(AiMatchResult.success(stubPayload("72.50", "MEDIUM")))
                .thenReturn(AiMatchResult.success(stubPayload("85.00", "HIGH")));

        // First match snapshot for Candidate A
        MvcResult first = mockMvc.perform(post("/api/v1/matches/jobs/" + job.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.algorithmVersion").value("v1.0.0-deterministic"))
                .andExpect(jsonPath("$.matchScore").value(72.50))
                .andExpect(jsonPath("$.confidenceLevel").value("MEDIUM"))
                .andExpect(jsonPath("$.latest").value(true))
                .andExpect(jsonPath("$.stale").value(false))
                .andReturn();
        UUID firstMatchId = UUID.fromString(objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asText());

        // Cross-user isolation: Candidate B cannot read Candidate A's match
        mockMvc.perform(get("/api/v1/matches/" + firstMatchId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/matches/jobs/" + job.getId())
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // Mark stale after job update
        int staleCount = jobMatchingService.markStaleForJob(job.getId());
        assertThat(staleCount).isEqualTo(1);

        mockMvc.perform(get("/api/v1/matches/jobs/" + job.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stale").value(true));

        // Second match snapshot preserves history and marks first as non-latest
        MvcResult second = mockMvc.perform(post("/api/v1/matches/jobs/" + job.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matchScore").value(85.00))
                .andExpect(jsonPath("$.latest").value(true))
                .andExpect(jsonPath("$.stale").value(false))
                .andReturn();
        UUID secondMatchId = UUID.fromString(objectMapper.readTree(second.getResponse().getContentAsString()).get("id").asText());
        assertThat(secondMatchId).isNotEqualTo(firstMatchId);

        // History retains both snapshots
        MvcResult historyResult = mockMvc.perform(get("/api/v1/matches/jobs/" + job.getId() + "/history")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode history = objectMapper.readTree(historyResult.getResponse().getContentAsString());
        assertThat(history).hasSize(2);
        assertThat(history.get(0).get("id").asText()).isEqualTo(secondMatchId.toString());
        assertThat(history.get(0).get("latest").asBoolean()).isTrue();
        assertThat(history.get(1).get("id").asText()).isEqualTo(firstMatchId.toString());
        assertThat(history.get(1).get("latest").asBoolean()).isFalse();

        // Feed returns only latest match for Candidate A
        mockMvc.perform(get("/api/v1/matches")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(secondMatchId.toString()));

        // AI service failure does not corrupt existing latest match
        when(aiMatchingClient.scoreMatch(any()))
                .thenReturn(AiMatchResult.failure("AI_SERVICE_UNAVAILABLE", "AI matching service is currently unavailable."));
        mockMvc.perform(post("/api/v1/matches/jobs/" + job.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("AI_SERVICE_UNAVAILABLE: AI matching service is currently unavailable."));

        mockMvc.perform(get("/api/v1/matches/jobs/" + job.getId())
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(secondMatchId.toString()))
                .andExpect(jsonPath("$.latest").value(true));
    }

    @Test
    void invalidUuidAndMissingJobReturnProperClientErrors() throws Exception {
        String token = registerAndLogin("match-err-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com");

        mockMvc.perform(post("/api/v1/matches/jobs/not-a-uuid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mockMvc.perform(get("/api/v1/matches/not-a-uuid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mockMvc.perform(post("/api/v1/matches/jobs/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mockMvc.perform(get("/api/v1/matches/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    private AiMatchScorePayload stubPayload(String score, String confidence) {
        return new AiMatchScorePayload(
                "v1.0.0-deterministic",
                new BigDecimal(score),
                new BigDecimal("80.00"),
                new BigDecimal("100.00"),
                new BigDecimal("85.00"),
                confidence,
                "MATCHED",
                "MATCHED",
                "MATCHED",
                "UNKNOWN",
                new SkillComparisonDto(List.of("Java"), List.of("PostgreSQL"), List.of(), List.of("Docker")),
                List.of(new FactorResultDto("SKILLS", 55.0, "PARTIAL", 80.0, "Matched 1/2 required skills.")),
                List.of("JOB_GRADUATION_UNSPECIFIED"),
                "Score " + score + "/100 (" + confidence + " confidence).",
                "Required matched: Java",
                "Required not found on resume/profile: PostgreSQL.",
                "Experience fit: MATCHED | Location fit: MATCHED"
        );
    }

    private Job seedActiveJob() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Company company = new Company();
        company.setName("MatchTestCo " + suffix);
        company.setNormalizedName("matchtestco " + suffix);
        company.setSlug("matchtestco-" + suffix);
        company.setOfficialWebsite("https://example-" + suffix + ".com");
        company.setNormalizedDomain("example-" + suffix + ".com");
        company.setCareersUrl("https://example-" + suffix + ".com/careers");
        company.setHeadquartersLocation("Bengaluru, India");
        company.setIndustry(CompanyIndustry.PRODUCT_TECH);
        company.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        company = companyRepository.save(company);

        Job job = new Job();
        job.setCompany(company);
        job.setCanonicalUrl("https://example.com/jobs/" + suffix);
        job.setCanonicalUrlHash(sha256(job.getCanonicalUrl()));
        job.setDedupFingerprint(sha256("fp-" + suffix));
        job.setTitle("Java Backend Developer");
        job.setNormalizedTitle("java backend developer");
        job.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        job.setWorkMode(WorkMode.HYBRID);
        job.setEmploymentType(JobEmploymentType.FULL_TIME);
        job.setDescription("Synthetic backend role description.");
        job.setStatus(JobStatus.ACTIVE);
        Instant now = Instant.now();
        job.setFirstSeenAt(now);
        job.setLastSeenAt(now);
        job = jobRepository.save(job);

        JobLocation loc = new JobLocation();
        loc.setJob(job);
        loc.setCity("Bengaluru");
        loc.setState("Karnataka");
        loc.setCountryCode("IN");
        loc.setRemote(false);
        loc.setRawLocationText("Bengaluru, India");
        jobLocationRepository.save(loc);

        String skillNorm = "java-match-" + suffix;
        Skill java = skillRepository.findByNormalizedName(skillNorm).orElseGet(() -> {
            Skill s = new Skill();
            s.setName("Java Match " + suffix);
            s.setNormalizedName(skillNorm);
            s.setCategory(SkillCategory.TECHNICAL);
            return skillRepository.save(s);
        });
        JobSkill js = new JobSkill();
        js.setJob(job);
        js.setSkill(java);
        js.setRequirementType(SkillRequirementType.REQUIRED);
        jobSkillRepository.save(js);

        return job;
    }

    private String registerAndLogin(String email) throws Exception {
        String payload = """
                {
                  "email": "%s",
                  "password": "Password@123",
                  "firstName": "Match",
                  "lastName": "Candidate"
                }
                """.formatted(email);
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(reg.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String sha256(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
