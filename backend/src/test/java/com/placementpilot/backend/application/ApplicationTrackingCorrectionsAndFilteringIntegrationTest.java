package com.placementpilot.backend.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.application.dto.ApplicationDtos.CreateApplicationRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.CreateInterviewRoundRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.MarkAppliedRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.OfferRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.StatusUpdateRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.UpdateApplicationRequest;
import com.placementpilot.backend.application.entity.InterviewMode;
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
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.entity.MatchingAlgorithmVersion;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApplicationTrackingCorrectionsAndFilteringIntegrationTest {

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

    @Test
    void snapshotReevaluatesOnResumeChangeDuringSubmissionAndLocksAfterSubmit() throws Exception {
        User u = createUser("snap_fix");
        User other = createUser("snap_other");
        CustomUserDetails principal = new CustomUserDetails(u, List.of("ROLE_USER"));
        Job job = createJob("Backend Engineer", "AlphaCorp", "Hyderabad", JobEmploymentType.FULL_TIME, WorkMode.HYBRID);
        Job otherJob = createJob("Frontend Engineer", "BetaCorp", "Bengaluru", JobEmploymentType.FULL_TIME, WorkMode.REMOTE);

        Resume rA = createResume(u, "resume_A.pdf");
        Resume rB = createResume(u, "resume_B.pdf");
        Resume otherResume = createResume(other, "other.pdf");
        JobMatch matchForA = createMatch(u, job, rA, "91.00");
        JobMatch matchForOtherJob = createMatch(u, otherJob, rA, "85.00");

        // Reject match belonging to another job.
        mockMvc.perform(post("/api/v1/applications").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateApplicationRequest(
                                job.getId(), rA.getId(), matchForOtherJob.getId(), null, null, null, null, null))))
                .andExpect(status().isNotFound());

        // Reject cross-user resume.
        mockMvc.perform(post("/api/v1/applications").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateApplicationRequest(
                                job.getId(), otherResume.getId(), null, null, null, null, null, null))))
                .andExpect(status().isNotFound());

        // Create with Resume A -> snapshots 91.00.
        MvcResult created = mockMvc.perform(post("/api/v1/applications").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateApplicationRequest(
                                job.getId(), rA.getId(), matchForA.getId(), null, null, null, null, null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.snapshotResumeName").value("resume_A.pdf"))
                .andExpect(jsonPath("$.snapshotMatchScore").value(91.0))
                .andReturn();
        String appId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

        // Submit with Resume B (no match for B) -> snapshot MUST clear score instead of keeping A's score.
        Instant submittedAt = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        mockMvc.perform(post("/api/v1/applications/" + appId + "/mark-applied").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MarkAppliedRequest(
                                rB.getId(), submittedAt, "REF-B1", "Submitted with B"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.snapshotResumeName").value("resume_B.pdf"))
                .andExpect(jsonPath("$.snapshotMatchScore").doesNotExist());

        // Repeated submission is idempotent and preserves original timestamp.
        mockMvc.perform(post("/api/v1/applications/" + appId + "/mark-applied").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new MarkAppliedRequest(
                                rA.getId(), Instant.now(), "REF-SECOND", "Duplicate submit"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.snapshotResumeName").value("resume_B.pdf"))
                .andExpect(jsonPath("$.appliedAt").value(submittedAt.toString()));

        // Ordinary metadata update CANNOT overwrite resume on submitted application.
        mockMvc.perform(patch("/api/v1/applications/" + appId).with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateApplicationRequest(
                                rA.getId(), null, null, null, null, null))))
                .andExpect(status().isBadRequest());

        // Explicit audited correction CAN update resume + re-resolve matching score.
        mockMvc.perform(patch("/api/v1/applications/" + appId + "/status").with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StatusUpdateRequest(
                                ApplicationStatus.SUBMITTED, "Corrected resume actually uploaded was A",
                                true, null, rA.getId(), submittedAt, "REF-A1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.snapshotResumeName").value("resume_A.pdf"))
                .andExpect(jsonPath("$.snapshotMatchScore").value(91.0));
    }

    @Test
    void analyticsCountOnlyExplicitMilestonesAndExcludeUndecidedOffersFromAcceptanceRate() throws Exception {
        User u = createUser("analytics_fix");
        CustomUserDetails principal = new CustomUserDetails(u, List.of("ROLE_USER"));
        Resume r = createResume(u, "cv.pdf");

        // App 1: SUBMITTED -> OFFER -> OFFER_ACCEPTED (direct offer: NO shortlist, NO interview!)
        String a1 = createAndSubmit(u, principal, createJob("Role 1", "Co1", "Hyd", JobEmploymentType.FULL_TIME, WorkMode.REMOTE), r, "80.00");
        transition(principal, a1, ApplicationStatus.OFFER);
        upsertOffer(principal, a1, OfferDecision.ACCEPTED);

        // App 2: SUBMITTED -> INTERVIEW (2 rounds) -> OFFER -> OFFER_DECLINED
        String a2 = createAndSubmit(u, principal, createJob("Role 2", "Co2", "Blr", JobEmploymentType.FULL_TIME, WorkMode.HYBRID), r, "90.00");
        transition(principal, a2, ApplicationStatus.INTERVIEW);
        addRound(principal, a2, 1, InterviewRoundType.ONLINE_ASSESSMENT, Instant.now().plus(2, ChronoUnit.DAYS));
        addRound(principal, a2, 2, InterviewRoundType.TECHNICAL_INTERVIEW, Instant.now().plus(4, ChronoUnit.DAYS));
        transition(principal, a2, ApplicationStatus.OFFER);
        upsertOffer(principal, a2, OfferDecision.DECLINED);

        // App 3: SUBMITTED -> OFFER (undecided — MUST NOT enter offerAcceptanceRate denominator)
        String a3 = createAndSubmit(u, principal, createJob("Role 3", "Co3", "Pune", JobEmploymentType.INTERNSHIP, WorkMode.ONSITE), r, "70.00");
        transition(principal, a3, ApplicationStatus.OFFER);

        // App 4: SUBMITTED -> INTERVIEW -> REJECTED (historical interview preserved after rejection)
        String a4 = createAndSubmit(u, principal, createJob("Role 4", "Co4", "Hyd", JobEmploymentType.FULL_TIME, WorkMode.HYBRID), r, "60.00");
        transition(principal, a4, ApplicationStatus.INTERVIEW);
        transition(principal, a4, ApplicationStatus.REJECTED);

        // 4 submitted: 0 shortlisted (0%), 2 interviewed (50%), 3 offered (75%), 1 accepted / 2 decided (50%).
        mockMvc.perform(get("/api/v1/applications/statistics").with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmitted").value(4))
                .andExpect(jsonPath("$.offersReceived").value(3))
                .andExpect(jsonPath("$.offersAccepted").value(1))
                .andExpect(jsonPath("$.offersDeclined").value(1))
                .andExpect(jsonPath("$.rejections").value(1))
                .andExpect(jsonPath("$.assessmentsPending").value(1))
                .andExpect(jsonPath("$.applicationToShortlistRate").value(0.0))
                .andExpect(jsonPath("$.applicationToInterviewRate").value(50.0))
                .andExpect(jsonPath("$.applicationToOfferRate").value(75.0))
                .andExpect(jsonPath("$.offerAcceptanceRate").value(50.0))
                .andExpect(jsonPath("$.averageMatchScore").value(75.0));
    }

    @Test
    void filteringSortingPaginationAndValidationWorkWithoutDuplicates() throws Exception {
        User u = createUser("filter_fix");
        CustomUserDetails principal = new CustomUserDetails(u, List.of("ROLE_USER"));
        Resume r1 = createResume(u, "r1.pdf");
        Resume r2 = createResume(u, "r2.pdf");

        String a1 = createAndSubmit(u, principal, createJob("Java Developer", "AcmeTech", "Hyderabad", JobEmploymentType.FULL_TIME, WorkMode.HYBRID), r1, "95.00");
        addRound(principal, a1, 1, InterviewRoundType.TECHNICAL_INTERVIEW, Instant.now().plus(1, ChronoUnit.DAYS));
        addRound(principal, a1, 2, InterviewRoundType.HR_INTERVIEW, Instant.now().plus(2, ChronoUnit.DAYS));
        mockMvc.perform(patch("/api/v1/applications/" + a1).with(user(principal))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateApplicationRequest(
                                null, null, LocalDate.now().plusDays(3), null, null, null))))
                .andExpect(status().isOk());

        createAndSubmit(u, principal, createJob("Python Intern", "BetaSoft", "Bengaluru", JobEmploymentType.INTERNSHIP, WorkMode.REMOTE), r2, "62.00");

        // Multi-round EXISTS subquery returns exactly 1 application (no duplicate rows).
        mockMvc.perform(get("/api/v1/applications")
                        .param("hasUpcomingInterviews", "true")
                        .param("hasPendingFollowUp", "true")
                        .param("company", "acme")
                        .param("minMatchScore", "85")
                        .param("workMode", "HYBRID")
                        .param("sort", "matchScore,desc")
                        .with(user(principal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].snapshotCompanyName").value("AcmeTech"));

        // Invalid sort field -> 400.
        mockMvc.perform(get("/api/v1/applications").param("sort", "nonExistentField").with(user(principal)))
                .andExpect(status().isBadRequest());

        // Inverted score range -> 400.
        mockMvc.perform(get("/api/v1/applications")
                        .param("minMatchScore", "90").param("maxMatchScore", "40")
                        .with(user(principal)))
                .andExpect(status().isBadRequest());
    }

    private String createAndSubmit(User u, CustomUserDetails p, Job j, Resume r, String score) throws Exception {
        JobMatch m = createMatch(u, j, r, score);
        MvcResult res = mockMvc.perform(post("/api/v1/applications").with(user(p))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateApplicationRequest(
                                j.getId(), r.getId(), m.getId(), null, null, null, null, null))))
                .andExpect(status().isCreated())
                .andReturn();
        String id = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
        mockMvc.perform(post("/api/v1/applications/" + id + "/mark-applied").with(user(p)))
                .andExpect(status().isOk());
        return id;
    }

    private void transition(CustomUserDetails p, String appId, ApplicationStatus status) throws Exception {
        mockMvc.perform(patch("/api/v1/applications/" + appId + "/status").with(user(p))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StatusUpdateRequest(status, "step", false, null))))
                .andExpect(status().isOk());
    }

    private void upsertOffer(CustomUserDetails p, String appId, OfferDecision decision) throws Exception {
        mockMvc.perform(put("/api/v1/applications/" + appId + "/offer").with(user(p))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new OfferRequest(
                                LocalDate.now(), "SE", "FULL_TIME", "Hyd", "HYBRID",
                                null, null, null, null, null, null, "INR", decision, LocalDate.now(), null))))
                .andExpect(status().isOk());
    }

    private void addRound(CustomUserDetails p, String appId, int num, InterviewRoundType type, Instant when) throws Exception {
        mockMvc.perform(post("/api/v1/applications/" + appId + "/interviews").with(user(p))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateInterviewRoundRequest(
                                num, type, type.name(), InterviewMode.ONLINE, when, "Asia/Kolkata",
                                60, "https://meet.example.com/" + num, null, null, null))))
                .andExpect(status().isCreated());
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

    private Resume createResume(User u, String name) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        ResumeCollection rc = new ResumeCollection();
        rc.setUser(u);
        rc.setDisplayName(name);
        rc.setNextVersionNumber(2);
        rc = resumeCollectionRepository.saveAndFlush(rc);

        Resume r = new Resume();
        r.setUser(u);
        r.setCollection(rc);
        r.setDisplayName(name);
        r.setVersionNumber(1);
        r.setFileName(name);
        r.setContentType("application/pdf");
        r.setFileSizeBytes(1024L);
        r.setStorageProvider(ResumeStorageProvider.LOCAL);
        r.setStorageKey("t/" + s + "/" + name);
        r.setChecksumSha256(sha256(s + name));
        r.setUploadedAt(Instant.now());
        r.setPrimary(true);
        r.setParseStatus(ResumeParseStatus.PARSED);
        return resumeRepository.saveAndFlush(r);
    }

    private Job createJob(String title, String companyName, String city, JobEmploymentType et, WorkMode wm) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug("flt-" + s);
        c.setName(companyName);
        c.setNormalizedName(companyName.toLowerCase());
        c.setOfficialWebsite("https://flt-" + s + ".example.com");
        c.setNormalizedDomain("flt-" + s + ".example.com");
        c.setCareersUrl("https://flt-" + s + ".example.com/careers");
        c.setHeadquartersLocation(city + ", India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        c = companyRepository.saveAndFlush(c);

        Job j = new Job();
        j.setCompany(c);
        j.setCanonicalUrl("https://flt-" + s + ".example.com/jobs/1");
        j.setCanonicalUrlHash(sha256("u-" + s));
        j.setDedupFingerprint(sha256("f-" + s));
        j.setTitle(title);
        j.setNormalizedTitle(title.toLowerCase());
        j.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        j.setWorkMode(wm);
        j.setEmploymentType(et);
        j.setDescription("Role description.");
        j.setStatus(JobStatus.ACTIVE);
        j.setFirstSeenAt(Instant.now().minusSeconds(3600));
        j.setLastSeenAt(Instant.now());
        j.setRepostCount(0);
        j = jobRepository.saveAndFlush(j);

        JobLocation loc = new JobLocation();
        loc.setJob(j);
        loc.setCity(city);
        loc.setCountryCode("IN");
        loc.setRemote(wm == WorkMode.REMOTE);
        loc.setRawLocationText(city + ", India");
        jobLocationRepository.saveAndFlush(loc);
        return j;
    }

    private JobMatch createMatch(User u, Job j, Resume r, String score) {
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
        return matchRepo.saveAndFlush(m);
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
