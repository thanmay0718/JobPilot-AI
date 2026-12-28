package com.placementpilot.backend.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.application.dto.ApplicationDtos.CreateApplicationRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.CreateInterviewRoundRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.MarkAppliedRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.OfferRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.RecruiterRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.SaveJobRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.StatusUpdateRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.UpdateInterviewRoundRequest;
import com.placementpilot.backend.application.entity.InterviewMode;
import com.placementpilot.backend.application.entity.InterviewRoundStatus;
import com.placementpilot.backend.application.entity.InterviewRoundType;
import com.placementpilot.backend.application.entity.OfferDecision;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchDetailsPayload;
import com.placementpilot.backend.matching.dto.MatchDtos.SkillComparisonDto;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.entity.MatchingAlgorithmVersion;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import com.placementpilot.backend.matching.repository.MatchingAlgorithmVersionRepository;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.entity.ResumeCollection;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApplicationTrackingIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private JobLocationRepository jobLocationRepository;
    @Autowired private ResumeRepository resumeRepository;
    @Autowired private ResumeCollectionRepository resumeCollectionRepository;
    @Autowired private MatchingAlgorithmVersionRepository algoRepo;
    @Autowired private JobMatchRepository matchRepo;
    @Autowired private MatchExplanationRepository explanationRepo;

    @Test
    void fullApplicationLifecycleHistoryAndStatisticsJourney() throws Exception {
        User u = createUser("app_journey");
        CustomUserDetails principal = new CustomUserDetails(u, List.of("ROLE_USER"));
        Job job = createJob("Java Backend Engineer", "AcmeTech");
        Resume r1 = createResume(u, "resume_v1.pdf", true);
        JobMatch match = createMatch(u, job, r1, "92.50", List.of("Java", "Spring Boot"), List.of("Docker"));

        // 1. Save job twice (idempotent).
        SaveJobRequest saveReq = new SaveJobRequest(job.getId(), "Strong backend fit");
        mockMvc.perform(post("/api/v1/saved-jobs").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(saveReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(job.getId().toString()))
                .andExpect(jsonPath("$.alreadyApplied").value(false));

        mockMvc.perform(post("/api/v1/saved-jobs").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(saveReq)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/saved-jobs").with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // 2. Create application (captures historical snapshot).
        CreateApplicationRequest createReq = new CreateApplicationRequest(
                job.getId(), r1.getId(), match.getId(), null, "JOB_MATCH_ALERT",
                null, LocalDate.now().plusDays(7), "Initial interest");
        MvcResult createRes = mockMvc.perform(post("/api/v1/applications").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.snapshotJobTitle").value("Java Backend Engineer"))
                .andExpect(jsonPath("$.snapshotMatchScore").value(92.50))
                .andExpect(jsonPath("$.snapshotResumeName").value("resume_v1.pdf"))
                .andReturn();
        String appId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asText();

        // Duplicate application returns 409 Conflict.
        mockMvc.perform(post("/api/v1/applications").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isConflict());

        // 3. Approve then explicitly mark applied (never auto-submitted).
        mockMvc.perform(post("/api/v1/applications/" + appId + "/approve").with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        MarkAppliedRequest appliedReq = new MarkAppliedRequest(
                r1.getId(), Instant.now().truncatedTo(ChronoUnit.SECONDS), "REQ-2026-001", "Applied via careers portal");
        mockMvc.perform(post("/api/v1/applications/" + appId + "/mark-applied").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(appliedReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.referenceNumber").value("REQ-2026-001"));

        // Verify job title change later does NOT mutate historical snapshot.
        job.setTitle("Renamed Senior Engineer");
        jobRepository.saveAndFlush(job);
        // Upload newer resume; original snapshot resume name stays resume_v1.pdf.
        createResume(u, "resume_v2.pdf", true);

        mockMvc.perform(get("/api/v1/applications/" + appId).with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.snapshotJobTitle").value("Java Backend Engineer"))
                .andExpect(jsonPath("$.snapshotResumeName").value("resume_v1.pdf"));

        // 4. Remove bookmark and verify application history remains intact.
        mockMvc.perform(delete("/api/v1/saved-jobs/" + job.getId()).with(user(principal)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/applications/" + appId).with(user(principal)))
                .andExpect(status().isOk());

        // 5. Progress through UNDER_REVIEW -> SHORTLISTED -> ASSESSMENT -> INTERVIEW.
        for (ApplicationStatus next : List.of(
                ApplicationStatus.UNDER_REVIEW,
                ApplicationStatus.SHORTLISTED,
                ApplicationStatus.ASSESSMENT,
                ApplicationStatus.INTERVIEW)) {
            mockMvc.perform(patch("/api/v1/applications/" + appId + "/status").with(user(principal))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new StatusUpdateRequest(next, "Stage " + next.name(), false, null))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(next.name()));
        }

        // 6. Add assessment round & complete, tech interview & pass, HR interview (upcoming).
        CreateInterviewRoundRequest assessReq = new CreateInterviewRoundRequest(
                1, InterviewRoundType.ONLINE_ASSESSMENT, "DSA Coding Test", InterviewMode.ONLINE,
                Instant.now().minus(1, ChronoUnit.DAYS), "Asia/Kolkata", 90,
                "https://assessments.example.com/123", null, null, "Practice graphs");
        MvcResult assessRes = mockMvc.perform(post("/api/v1/applications/" + appId + "/interviews")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(assessReq)))
                .andExpect(status().isCreated())
                .andReturn();
        String assessId = objectMapper.readTree(assessRes.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(patch("/api/v1/applications/" + appId + "/interviews/" + assessId)
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateInterviewRoundRequest(
                                InterviewRoundStatus.COMPLETED, null, null, null, null, null, null, null,
                                null, "Solved 2/2", "PASSED", Instant.now()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        CreateInterviewRoundRequest techReq = new CreateInterviewRoundRequest(
                2, InterviewRoundType.TECHNICAL_INTERVIEW, "Java Backend Round", InterviewMode.ONLINE,
                Instant.now().plus(2, ChronoUnit.DAYS), "Asia/Kolkata", 60,
                "https://meet.example.com/tech", null, "Priya R", "Review Spring Boot");
        mockMvc.perform(post("/api/v1/applications/" + appId + "/interviews")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(techReq)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/applications/upcoming-interviews").with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].roundType").value("TECHNICAL_INTERVIEW"));

        // 7. Upsert recruiter.
        RecruiterRequest recReq = new RecruiterRequest(
                "Ananya Sharma", "Senior Recruiter", "AcmeTech", "ananya@acmetech.example.com",
                "+919000000001", "https://linkedin.example.com/in/ananya",
                LocalDate.now(), LocalDate.now().plusDays(3), "Responsive contact");
        mockMvc.perform(put("/api/v1/applications/" + appId + "/recruiter")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(recReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ananya Sharma"));

        // 8. Transition to OFFER and upsert offer with ACCEPTED -> auto-transitions to OFFER_ACCEPTED.
        mockMvc.perform(patch("/api/v1/applications/" + appId + "/status").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new StatusUpdateRequest(ApplicationStatus.OFFER, "Offer received", false, null))))
                .andExpect(status().isOk());

        OfferRequest offerReq = new OfferRequest(
                LocalDate.now(), "Software Engineer", "FULL_TIME", "Hyderabad", "HYBRID",
                LocalDate.now().plusDays(30), LocalDate.now().plusDays(7),
                new BigDecimal("1800000.00"), new BigDecimal("1500000.00"), new BigDecimal("300000.00"),
                null, "INR", OfferDecision.ACCEPTED, LocalDate.now(), "Great team");
        mockMvc.perform(put("/api/v1/applications/" + appId + "/offer")
                        .with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(offerReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("ACCEPTED"));

        mockMvc.perform(get("/api/v1/applications/" + appId).with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OFFER_ACCEPTED"));

        // 9. Immutable history recorded all transitions.
        MvcResult histRes = mockMvc.perform(get("/api/v1/applications/" + appId + "/history").with(user(principal)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode history = objectMapper.readTree(histRes.getResponse().getContentAsString());
        assertThat(history.size()).isGreaterThanOrEqualTo(9);

        // 10. Statistics accurately reflect conversions and scores.
        mockMvc.perform(get("/api/v1/applications/statistics").with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmitted").value(1))
                .andExpect(jsonPath("$.offersAccepted").value(1))
                .andExpect(jsonPath("$.interviewsCompleted").value(1))
                .andExpect(jsonPath("$.upcomingInterviews").value(1))
                .andExpect(jsonPath("$.averageMatchScore").value(92.5))
                .andExpect(jsonPath("$.applicationToShortlistRate").value(100.0))
                .andExpect(jsonPath("$.applicationToInterviewRate").value(100.0))
                .andExpect(jsonPath("$.applicationToOfferRate").value(100.0))
                .andExpect(jsonPath("$.offerAcceptanceRate").value(100.0));
    }

    @Test
    void enforcesCrossUserIsolationUnauthenticatedAccessAndValidation() throws Exception {
        User owner = createUser("app_owner");
        User other = createUser("app_other");
        CustomUserDetails ownerPrincipal = new CustomUserDetails(owner, List.of("ROLE_USER"));
        CustomUserDetails otherPrincipal = new CustomUserDetails(other, List.of("ROLE_USER"));
        Job job = createJob("Platform Engineer", "ShieldCo");

        // Unauthenticated requests are rejected.
        mockMvc.perform(get("/api/v1/applications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/saved-jobs")).andExpect(status().isUnauthorized());

        // Invalid URL is rejected.
        CreateApplicationRequest badUrl = new CreateApplicationRequest(
                job.getId(), null, null, "javascript:alert(1)", null, null, null, null);
        mockMvc.perform(post("/api/v1/applications").with(user(ownerPrincipal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badUrl)))
                .andExpect(status().isBadRequest());

        // Owner creates application.
        MvcResult created = mockMvc.perform(post("/api/v1/applications").with(user(ownerPrincipal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateApplicationRequest(job.getId(), null, null, null, null, null, null, null))))
                .andExpect(status().isCreated())
                .andReturn();
        String appId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

        // Invalid status jump returns 400.
        mockMvc.perform(patch("/api/v1/applications/" + appId + "/status").with(user(ownerPrincipal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new StatusUpdateRequest(ApplicationStatus.OFFER, "jump", false, null))))
                .andExpect(status().isBadRequest());

        // Rejection & withdrawal path works on valid application.
        mockMvc.perform(patch("/api/v1/applications/" + appId + "/status").with(user(ownerPrincipal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new StatusUpdateRequest(ApplicationStatus.WITHDRAWN, "Accepted elsewhere", false, "Accepted another offer"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WITHDRAWN"));

        // Other user cannot access owner's application or sub-resources (404).
        mockMvc.perform(get("/api/v1/applications/" + appId).with(user(otherPrincipal))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/applications/" + appId + "/history").with(user(otherPrincipal))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/applications/" + appId + "/interviews").with(user(otherPrincipal))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/applications/" + appId + "/recruiter").with(user(otherPrincipal))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/applications/" + appId + "/offer").with(user(otherPrincipal))).andExpect(status().isNotFound());

        // Other user empty statistics return safe zeros (no divide-by-zero).
        mockMvc.perform(get("/api/v1/applications/statistics").with(user(otherPrincipal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmitted").value(0))
                .andExpect(jsonPath("$.applicationToOfferRate").value(0));
    }

    private User createUser(String prefix) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User u = new User();
        u.setEmail(prefix + "-" + s + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        u.setEmailVerifiedAt(Instant.now());
        return userRepository.saveAndFlush(u);
    }

    private Resume createResume(User u, String fileName, boolean primary) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        ResumeCollection rc = new ResumeCollection();
        rc.setUser(u);
        rc.setDisplayName(fileName);
        rc.setNextVersionNumber(2);
        rc = resumeCollectionRepository.saveAndFlush(rc);

        Resume r = new Resume();
        r.setUser(u);
        r.setCollection(rc);
        r.setDisplayName(fileName);
        r.setVersionNumber(1);
        r.setFileName(fileName);
        r.setContentType("application/pdf");
        r.setFileSizeBytes(12345L);
        r.setStorageProvider(ResumeStorageProvider.LOCAL);
        r.setStorageKey("test/" + s + "/" + fileName);
        r.setChecksumSha256(sha256(s + fileName));
        r.setUploadedAt(Instant.now());
        r.setPrimary(primary);
        r.setParseStatus(ResumeParseStatus.PARSED);
        return resumeRepository.saveAndFlush(r);
    }

    private Job createJob(String title, String companyName) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug("appco-" + s);
        c.setName(companyName);
        c.setNormalizedName(companyName.toLowerCase());
        c.setOfficialWebsite("https://appco-" + s + ".example.com");
        c.setNormalizedDomain("appco-" + s + ".example.com");
        c.setCareersUrl("https://appco-" + s + ".example.com/careers");
        c.setHeadquartersLocation("Hyderabad, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        c = companyRepository.saveAndFlush(c);

        Job j = new Job();
        j.setCompany(c);
        j.setCanonicalUrl("https://appco-" + s + ".example.com/jobs/1");
        j.setCanonicalUrlHash(sha256("url-" + s));
        j.setDedupFingerprint(sha256("fp-" + s));
        j.setTitle(title);
        j.setNormalizedTitle(title.toLowerCase());
        j.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        j.setWorkMode(WorkMode.HYBRID);
        j.setEmploymentType(JobEmploymentType.FULL_TIME);
        j.setDescription("Build Java backend services.");
        j.setStatus(JobStatus.ACTIVE);
        j.setFirstSeenAt(Instant.now().minusSeconds(3600));
        j.setLastSeenAt(Instant.now());
        j.setRepostCount(0);
        j = jobRepository.saveAndFlush(j);

        JobLocation loc = new JobLocation();
        loc.setJob(j);
        loc.setCity("Hyderabad");
        loc.setCountryCode("IN");
        loc.setRemote(false);
        loc.setRawLocationText("Hyderabad, India");
        jobLocationRepository.saveAndFlush(loc);
        return j;
    }

    private JobMatch createMatch(User u, Job j, Resume r, String score, List<String> matched, List<String> missing) {
        MatchingAlgorithmVersion v = algoRepo.findByVersionCode("v1.0.0-deterministic")
                .orElseGet(() -> {
                    MatchingAlgorithmVersion av = new MatchingAlgorithmVersion();
                    av.setVersionCode("v1.0.0-deterministic");
                    av.setDescription("test");
                    av.setActive(true);
                    return algoRepo.saveAndFlush(av);
                });
        JobMatch m = new JobMatch();
        m.setUser(u);
        m.setJob(j);
        m.setResume(r);
        m.setAlgorithmVersion(v);
        m.setMatchScore(new BigDecimal(score));
        m.setSkillMatchScore(new BigDecimal(score));
        m.setRoleRelevanceScore(new BigDecimal("100.00"));
        m.setDataCompletenessScore(new BigDecimal("100.00"));
        m.setConfidenceLevel("HIGH");
        m.setLocationCompatible(true);
        m.setGraduationEligible(true);
        m.setExperienceCompatible(true);
        m.setLatest(true);
        m.setStale(false);
        m.setGeneratedAt(Instant.now());
        m.setQualificationStatus(MatchQualificationStatus.QUALIFIED);
        m.setQualificationReason("test");
        m = matchRepo.saveAndFlush(m);

        MatchDetailsPayload details = new MatchDetailsPayload(
                "MATCHED", "MATCHED", "MATCHED", "UNKNOWN",
                new SkillComparisonDto(matched, missing, List.of(), List.of()),
                List.of(), List.of(), List.of("PARSED_RESUME")
        );
        MatchExplanation ex = new MatchExplanation();
        ex.setJobMatch(m);
        ex.setSummary("Score " + score);
        try {
            ex.setDetailsJson(objectMapper.writeValueAsString(details));
        } catch (Exception ignored) {
        }
        explanationRepo.saveAndFlush(ex);
        return m;
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
