package com.placementpilot.backend.company;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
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
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.security.CustomUserDetails;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CandidateCompanyIntelligenceIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private JobLocationRepository jobLocationRepository;
    @Autowired private MatchingAlgorithmVersionRepository algoRepo;
    @Autowired private JobMatchRepository matchRepo;
    @Autowired private MatchExplanationRepository explanationRepo;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    @org.springframework.transaction.annotation.Transactional
    void fiveThousandOpeningsAcrossFiveHundredCompaniesHaveStablePages() throws Exception {
        var principal = new CustomUserDetails(createUser("directory_scale"), List.of("ROLE_USER"));
        var ids = new java.util.HashSet<String>();
        var jobs = new java.util.ArrayList<Object[]>();
        // 509 at one company, nine each at the other 499. Roll back the whole fixture.
        for (int i = 0; i < 500; i++) {
            var company = createCompany("ScaleDirectory " + i, CompanyVerificationStatus.VERIFIED, true, "India");
            ids.add(company.getId().toString());
            for (int j = 0; j < (i == 0 ? 509 : 9); j++) {
                UUID jobId = UUID.randomUUID();
                String hash = jobId.toString().replace("-", "").repeat(2);
                jobs.add(new Object[]{jobId, company.getId(), "https://example.com/" + jobId, hash, hash});
            }
        }
        jdbc.batchUpdate("""
                INSERT INTO jobs (id,company_id,canonical_url,canonical_url_hash,dedup_fingerprint,
                    title,normalized_title,role_category,description,first_seen_at,last_seen_at)
                VALUES (?,?,?,?,?,'Java','java','JAVA_BACKEND_DEVELOPER','Fixture',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                """, jobs);
        for (int page = 0; page < 5; page++) {
            var response = mockMvc.perform(get("/api/v1/companies").param("q","ScaleDirectory")
                            .param("sortBy","openings").param("page", Integer.toString(page)).param("size","100")
                            .with(user(principal)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(500))
                    .andExpect(jsonPath("$.content", hasSize(100))).andReturn().getResponse();
            var rows = objectMapper.readTree(response.getContentAsByteArray()).get("content");
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                org.junit.jupiter.api.Assertions.assertTrue(ids.remove(row.get("id").asText()));
                org.junit.jupiter.api.Assertions.assertEquals(page == 0 && i == 0 ? 509 : 9,
                        row.get("activeOpenings").asInt());
            }
        }
        org.junit.jupiter.api.Assertions.assertTrue(ids.isEmpty());
    }

    @Test
    void relevanceSortsBeforePagingAndUsesOnlyTheCandidatesCurrentMatches() throws Exception {
        User u = createUser("directory_order");
        CustomUserDetails principal = new CustomUserDetails(u, List.of("ROLE_USER"));
        Company a = createCompany("DirectoryCheck A", CompanyVerificationStatus.VERIFIED, true, "India");
        Company b = createCompany("DirectoryCheck B", CompanyVerificationStatus.VERIFIED, true, "India");
        createJob(a, "Developer", JobStatus.ACTIVE, WorkMode.HYBRID, "Hyd");
        Job target = createJob(b, "Backend", JobStatus.ACTIVE, WorkMode.HYBRID, "Hyd");
        saveMatch(u, target, getAlgo(), false, MatchQualificationStatus.QUALIFIED,
                BigDecimal.valueOf(82), List.of("Java"), List.of("Docker"));
        for (int page = 0; page < 2; page++) {
            mockMvc.perform(get("/api/v1/companies").param("q","DirectoryCheck")
                            .param("page", Integer.toString(page)).param("size","1").with(user(principal)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].name").value(page == 0 ? b.getName() : a.getName()));
        }
    }

    @Test
    void candidateSeesOnlyVerifiedActiveCompaniesAndCombinedJobFiltersRequireSingleOpening() throws Exception {
        User u = createUser("co_owner");
        User other = createUser("co_other");
        CustomUserDetails p = new CustomUserDetails(u, List.of("ROLE_USER"));
        CustomUserDetails otherP = new CustomUserDetails(other, List.of("ROLE_USER"));

        Company verified = createCompany("AlphaTech", CompanyVerificationStatus.VERIFIED, true, "Bengaluru, India");
        Company pending = createCompany("PendingCorp", CompanyVerificationStatus.PENDING_VERIFICATION, true, "Bengaluru, India");
        Company rejected = createCompany("RejectedCorp", CompanyVerificationStatus.REJECTED, true, "Bengaluru, India");
        Company inactive = createCompany("InactiveCorp", CompanyVerificationStatus.VERIFIED, false, "Bengaluru, India");

        // Verified company HQ is Bengaluru, but has a Backend HYBRID job in Hyderabad (matched!)
        Job hydBackend = createJob(verified, "Java Backend Developer", JobStatus.ACTIVE, WorkMode.HYBRID, "Hyderabad");
        // Separate unrelated Frontend REMOTE job in Bengaluru
        Job blrFrontend = createJob(verified, "Frontend Engineer", JobStatus.ACTIVE, WorkMode.REMOTE, "Bengaluru");

        MatchingAlgorithmVersion algo = getAlgo();
        saveMatch(u, hydBackend, algo, false, MatchQualificationStatus.QUALIFIED, BigDecimal.valueOf(88), List.of("Java"), List.of("Docker"));
        // Stale match MUST be excluded from insights & best score
        saveMatch(u, blrFrontend, algo, true, MatchQualificationStatus.QUALIFIED, BigDecimal.valueOf(99), List.of(), List.of("StaleOnlySkill"));

        Application app = new Application();
        app.setUser(u);
        app.setJob(hydBackend);
        app.setApplicationUrl(hydBackend.getCanonicalUrl());
        app.setStatus(ApplicationStatus.SUBMITTED);
        app.setAppliedAt(Instant.now());
        app.setSnapshotJobTitle(hydBackend.getTitle());
        app.setSnapshotCompanyName(verified.getName());
        app.setSnapshotMatchScore(BigDecimal.valueOf(88));
        applicationRepository.saveAndFlush(app);

        // Unverified / rejected / inactive companies return 404
        mockMvc.perform(get("/api/v1/companies/{id}", pending.getId()).with(user(p))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/companies/{id}", rejected.getId()).with(user(p))).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/companies/{id}", inactive.getId()).with(user(p))).andExpect(status().isNotFound());

        // Combined filter: Hyderabad + Backend + HYBRID matches AlphaTech
        mockMvc.perform(get("/api/v1/companies")
                        .param("q", "AlphaTech")
                        .param("location", "Hyd")
                        .param("role", "Backend")
                        .param("workMode", "HYBRID")
                        .with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].bestMatchScore").value(88.0))
                .andExpect(jsonPath("$.content[0].previouslyApplied").value(true));

        // Non-matching combined filter (Hyderabad + Frontend) MUST return 0 (no cross-job qualification!)
        mockMvc.perform(get("/api/v1/companies")
                        .param("q", "AlphaTech")
                        .param("location", "Hyderabad")
                        .param("role", "Frontend")
                        .with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));

        // Insights exclude stale match (99% / StaleOnlySkill)
        mockMvc.perform(get("/api/v1/companies/{id}/insights", verified.getId()).with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analyzedJobsCount").value(1))
                .andExpect(jsonPath("$.bestMatchScore").value(88.0))
                .andExpect(jsonPath("$.missingRequiredSkills[0].skillName").value("Docker"));

        // Cross-user isolation: other user sees zero applications in company history
        mockMvc.perform(get("/api/v1/companies/{id}/history", verified.getId()).with(user(otherP)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSubmitted").value(0));

        // Filter options endpoint works
        mockMvc.perform(get("/api/v1/companies/filters").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.industries").isArray());
    }

    @Test
    void unverifiedRedirectedOrCredentialBearingCareersUrlsAreNeverExposed() throws Exception {
        User u = createUser("sec_owner");
        CustomUserDetails p = new CustomUserDetails(u, List.of("ROLE_USER"));

        Company pendingCareers = createCompany("PendingCareersCo", CompanyVerificationStatus.VERIFIED, true, "Bengaluru, India");
        pendingCareers.setCareersVerificationStatus(CareersVerificationStatus.NOT_CHECKED);
        pendingCareers.setCareersUrl("https://unverified.example.com/careers");
        pendingCareers = companyRepository.saveAndFlush(pendingCareers);

        Company redirectedCareers = createCompany("RedirectCareersCo", CompanyVerificationStatus.VERIFIED, true, "Bengaluru, India");
        redirectedCareers.setCareersVerificationStatus(CareersVerificationStatus.REDIRECTED);
        redirectedCareers.setCareersUrl("https://redirect.example.com/careers");
        redirectedCareers = companyRepository.saveAndFlush(redirectedCareers);

        Company credUrl = createCompany("CredUrlCo", CompanyVerificationStatus.VERIFIED, true, "Bengaluru, India");
        credUrl.setCareersVerificationStatus(CareersVerificationStatus.VERIFIED);
        credUrl.setCareersUrl("https://user:secret@example.com/careers");
        credUrl = companyRepository.saveAndFlush(credUrl);

        mockMvc.perform(get("/api/v1/companies/{id}", pendingCareers.getId()).with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.careersUrl").doesNotExist());

        mockMvc.perform(get("/api/v1/companies/{id}", redirectedCareers.getId()).with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.careersUrl").doesNotExist());

        mockMvc.perform(get("/api/v1/companies/{id}", credUrl.getId()).with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.careersUrl").doesNotExist());

        mockMvc.perform(get("/api/v1/companies").param("q", "PendingCareersCo").with(user(p)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].careersUrl").doesNotExist());
    }

    private MatchingAlgorithmVersion getAlgo() {
        return algoRepo.findByVersionCode("v1.0.0-deterministic").orElseGet(() -> {
            MatchingAlgorithmVersion v = new MatchingAlgorithmVersion();
            v.setVersionCode("v1.0.0-deterministic");
            v.setDescription("test");
            v.setActive(true);
            return algoRepo.saveAndFlush(v);
        });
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

    private Company createCompany(String name, CompanyVerificationStatus status, boolean active, String hq) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        Company c = new Company();
        c.setSlug("ci-" + s);
        c.setName(name);
        c.setNormalizedName(name.toLowerCase() + "_" + s);
        c.setOfficialWebsite("https://ci-" + s + ".example.com");
        c.setNormalizedDomain("ci-" + s + ".example.com");
        c.setCareersUrl("https://ci-" + s + ".example.com/careers");
        c.setHeadquartersLocation(hq);
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setVerificationStatus(status);
        c.setCareersVerificationStatus(CareersVerificationStatus.VERIFIED);
        c.setActive(active);
        return companyRepository.saveAndFlush(c);
    }

    private Job createJob(Company c, String title, JobStatus status, WorkMode wm, String city) {
        String s = UUID.randomUUID().toString().substring(0, 8);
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
        j.setWorkMode(wm);
        j.setStatus(status);
        j.setFirstSeenAt(Instant.now());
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

    private void saveMatch(
            User u, Job j, MatchingAlgorithmVersion algo, boolean stale,
            MatchQualificationStatus qual, BigDecimal score, List<String> matchedReq, List<String> missingReq
    ) throws Exception {
        JobMatch m = new JobMatch();
        m.setUser(u);
        m.setJob(j);
        m.setAlgorithmVersion(algo);
        m.setMatchScore(score);
        m.setSkillMatchScore(score);
        m.setRoleRelevanceScore(score);
        m.setConfidenceLevel("HIGH");
        m.setDataCompletenessScore(BigDecimal.valueOf(90));
        m.setLocationCompatible(true);
        m.setGraduationEligible(true);
        m.setExperienceCompatible(true);
        m.setLatest(true);
        m.setStale(stale);
        m.setGeneratedAt(Instant.now());
        m.setQualificationStatus(qual);
        m = matchRepo.saveAndFlush(m);

        MatchExplanation ex = new MatchExplanation();
        ex.setJobMatch(m);
        ex.setSummary("Summary");
        ex.setDetailsJson(objectMapper.writeValueAsString(new MatchDetailsPayload(
                "MATCH", "MATCH", "MATCH", "UNKNOWN",
                new SkillComparisonDto(matchedReq, missingReq, List.of(), List.of()),
                List.of(), List.of(), List.of()
        )));
        explanationRepo.saveAndFlush(ex);
    }

    private static String sha256(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
