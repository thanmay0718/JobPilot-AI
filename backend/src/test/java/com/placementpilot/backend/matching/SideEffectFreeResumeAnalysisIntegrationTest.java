package com.placementpilot.backend.matching;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.matching.client.AiMatchingClient;
import com.placementpilot.backend.matching.client.AiMatchingClient.AiMatchResult;
import com.placementpilot.backend.matching.dto.MatchDtos.AiMatchScorePayload;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchJobRequest;
import com.placementpilot.backend.matching.dto.MatchDtos.SkillComparisonDto;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeCollection;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.repository.ResumeCollectionRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.security.CustomUserDetails;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SideEffectFreeResumeAnalysisIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private ResumeCollectionRepository collectionRepository;
    @Autowired private ResumeRepository resumeRepository;
    @Autowired private JobMatchRepository matchRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationDeliveryLogRepository deliveryLogRepository;

    @MockitoBean private AiMatchingClient aiMatchingClient;

    @Test
    void analyzeNonPrimaryResumeHasZeroSideEffectsAndRejectsCrossUserAccess() throws Exception {
        User u = createUser("an_owner");
        User other = createUser("an_other");
        CustomUserDetails ownerP = new CustomUserDetails(u, List.of("ROLE_USER"));
        CustomUserDetails otherP = new CustomUserDetails(other, List.of("ROLE_USER"));

        Resume primary = createResume(u, "Primary CV", true);
        Resume secondary = createResume(u, "Backend Draft", false);
        Job job = createJob("Java Backend Engineer");

        when(aiMatchingClient.scoreMatch(any())).thenReturn(AiMatchResult.success(new AiMatchScorePayload(
                "v1.0.0-deterministic",
                new BigDecimal("82.50"),
                new BigDecimal("85.00"),
                new BigDecimal("90.00"),
                new BigDecimal("80.00"),
                "HIGH",
                "MATCH", "MATCH", "MATCH", "UNKNOWN",
                new SkillComparisonDto(List.of("Java"), List.of("Docker"), List.of(), List.of()),
                List.of(), List.of(),
                "Strong backend fit with one missing required skill.",
                "Java", "Docker", "Location compatible"
        )));

        long matchesBefore = matchRepository.count();
        long notifsBefore = notificationRepository.count();
        long logsBefore = deliveryLogRepository.count();

        // Analyze non-primary resume
        mockMvc.perform(post("/api/v1/matches/jobs/{jobId}/analyze", job.getId())
                        .with(user(ownerP))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MatchJobRequest(secondary.getId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sideEffectFree").value(true))
                .andExpect(jsonPath("$.resumeId").value(secondary.getId().toString()))
                .andExpect(jsonPath("$.resumeDisplayName").value("Backend Draft"))
                .andExpect(jsonPath("$.resumePrimary").value(false))
                .andExpect(jsonPath("$.matchScore").value(82.5));

        // Zero side effects verified!
        assertEquals(matchesBefore, matchRepository.count());
        assertEquals(notifsBefore, notificationRepository.count());
        assertEquals(logsBefore, deliveryLogRepository.count());
        assertTrue(resumeRepository.findById(primary.getId()).orElseThrow().isPrimary());

        // Cross-user access rejected with 404
        mockMvc.perform(post("/api/v1/matches/jobs/{jobId}/analyze", job.getId())
                        .with(user(otherP))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MatchJobRequest(secondary.getId()))))
                .andExpect(status().isNotFound());
    }

    private User createUser(String prefix) {
        User u = new User();
        u.setEmail(prefix + "_" + UUID.randomUUID() + "@jobpilot.test");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        u.setEmailVerifiedAt(Instant.now());
        return userRepository.saveAndFlush(u);
    }

    private Resume createResume(User u, String name, boolean isPrimary) {
        ResumeCollection rc = new ResumeCollection();
        rc.setUser(u);
        rc.setDisplayName(name);
        rc.setNextVersionNumber(2);
        rc = collectionRepository.saveAndFlush(rc);

        Resume r = new Resume();
        r.setUser(u);
        r.setCollection(rc);
        r.setDisplayName(name);
        r.setVersionNumber(1);
        r.setFileName(name.replace(" ", "_") + ".pdf");
        r.setStorageProvider(ResumeStorageProvider.LOCAL);
        r.setStorageKey("test/" + UUID.randomUUID() + ".pdf");
        r.setContentType("application/pdf");
        r.setFileSizeBytes(1024L);
        r.setChecksumSha256(sha256(UUID.randomUUID().toString()));
        r.setParseStatus(ResumeParseStatus.PENDING);
        r.setPrimary(isPrimary);
        r.setUploadedAt(Instant.now());
        return resumeRepository.saveAndFlush(r);
    }

    private Job createJob(String title) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug("sfe-" + s);
        c.setName("SfeCorp");
        c.setNormalizedName("sfecorp-" + s);
        c.setOfficialWebsite("https://sfe-" + s + ".example.com");
        c.setNormalizedDomain("sfe-" + s + ".example.com");
        c.setCareersUrl("https://sfe-" + s + ".example.com/careers");
        c.setHeadquartersLocation("Bengaluru, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        c = companyRepository.saveAndFlush(c);

        Job j = new Job();
        j.setCompany(c);
        j.setTitle(title);
        j.setNormalizedTitle(title.toLowerCase());
        j.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        j.setDescription("Desc");
        j.setCanonicalUrl("https://example.com/jobs/" + s);
        j.setCanonicalUrlHash(sha256(j.getCanonicalUrl()));
        j.setDedupFingerprint(sha256(title + s));
        j.setEmploymentType(JobEmploymentType.FULL_TIME);
        j.setWorkMode(WorkMode.HYBRID);
        j.setStatus(JobStatus.ACTIVE);
        j.setFirstSeenAt(Instant.now());
        j.setLastSeenAt(Instant.now());
        j.setRepostCount(0);
        return jobRepository.saveAndFlush(j);
    }

    private static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
