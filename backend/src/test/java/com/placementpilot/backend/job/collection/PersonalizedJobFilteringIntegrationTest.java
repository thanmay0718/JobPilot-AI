package com.placementpilot.backend.job.collection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.common.model.RoleCategory;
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
import com.placementpilot.backend.profile.entity.ExperienceLevel;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.skill.dto.JobPreferencesRequest;
import com.placementpilot.backend.skill.dto.PreferredLocationDto;
import com.placementpilot.backend.skill.dto.PreferredRoleDto;
import com.placementpilot.backend.skill.entity.RemotePreference;
import com.placementpilot.backend.user.dto.AuthResponse;
import com.placementpilot.backend.user.dto.RegisterRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PersonalizedJobFilteringIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobLocationRepository jobLocationRepository;

    @Autowired
    private UserProfileRepository userProfileRepository;

    @Test
    void requiresAuthenticationForEligibleJobs() {
        ResponseEntity<String> resp = restTemplate.getForEntity("/api/v1/jobs/eligible", String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void filtersJobsPerUserPreferencesWithAliasNormalizationUncertaintyAndIsolation() throws Exception {
        String runId = UUID.randomUUID().toString().substring(0, 8);
        Company company = createCompany(runId);

        // 1. Confirmed match for Candidate A (Bengaluru alias "Bangalore", 0-2 yrs, Hybrid, 12 LPA INR)
        Job confirmedJob = createJob(company, "Java Backend Developer " + runId,
                RoleCategory.JAVA_BACKEND_DEVELOPER, WorkMode.HYBRID, JobEmploymentType.FULL_TIME,
                JobStatus.ACTIVE, BigDecimal.ZERO, new BigDecimal("2.0"),
                new BigDecimal("1200000"), new BigDecimal("1800000"), "INR",
                "Bangalore, Karnataka, India", "Bangalore", false);

        // 2. Partial-unknown match for Candidate A (Hyderabad, missing salary & experience, UNSPECIFIED workMode)
        Job partialUnknownJob = createJob(company, "SDE I " + runId,
                RoleCategory.SDE_SOFTWARE_ENGINEER, WorkMode.UNSPECIFIED, JobEmploymentType.FULL_TIME,
                JobStatus.ACTIVE, null, null, null, null, "INR",
                "Hyderabad, India", "Hyderabad", false);

        // 3. Currency mismatch (USD salary, should NOT be excluded, marked SALARY_CURRENCY_MISMATCH)
        Job usdJob = createJob(company, "Software Engineer USD " + runId,
                RoleCategory.SDE_SOFTWARE_ENGINEER, WorkMode.HYBRID, JobEmploymentType.FULL_TIME,
                JobStatus.ACTIVE, BigDecimal.ZERO, new BigDecimal("2.0"),
                new BigDecimal("80000"), new BigDecimal("100000"), "USD",
                "Bengaluru, India", "Bengaluru", false);

        // 4. Excluded for Candidate A: requires 4+ years experience
        Job seniorJob = createJob(company, "Senior Java Backend " + runId,
                RoleCategory.JAVA_BACKEND_DEVELOPER, WorkMode.HYBRID, JobEmploymentType.FULL_TIME,
                JobStatus.ACTIVE, new BigDecimal("4.0"), new BigDecimal("8.0"),
                new BigDecimal("3000000"), new BigDecimal("4000000"), "INR",
                "Bengaluru, India", "Bengaluru", false);

        // 5. Excluded for Candidate A: EXPIRED
        Job expiredJob = createJob(company, "Expired SDE " + runId,
                RoleCategory.SDE_SOFTWARE_ENGINEER, WorkMode.HYBRID, JobEmploymentType.FULL_TIME,
                JobStatus.EXPIRED, BigDecimal.ZERO, new BigDecimal("1.0"),
                new BigDecimal("1200000"), new BigDecimal("1500000"), "INR",
                "Bengaluru, India", "Bengaluru", false);

        // 6. Internship in Pune for Candidate B
        Job internJob = createJob(company, "Software Engineering Intern " + runId,
                RoleCategory.SOFTWARE_ENGINEERING_INTERN, WorkMode.ONSITE, JobEmploymentType.INTERNSHIP,
                JobStatus.ACTIVE, BigDecimal.ZERO, BigDecimal.ZERO,
                null, null, "INR",
                "Pune, Maharashtra, India", "Pune", false);

        // Register Candidate A: Fresher, Bengaluru & Hyderabad, JAVA_BACKEND + SDE, HYBRID, min 10 LPA INR
        AuthResponse authA = register("candA-" + runId + "@test.com", "Candidate", "A");
        updatePreferences(authA.accessToken(), new JobPreferencesRequest(
                RemotePreference.HYBRID,
                new BigDecimal("1000000"),
                null,
                "INR",
                (short) 70,
                (short) 0,
                List.of(
                        new PreferredRoleDto(RoleCategory.JAVA_BACKEND_DEVELOPER, (short) 1),
                        new PreferredRoleDto(RoleCategory.SDE_SOFTWARE_ENGINEER, (short) 2)
                ),
                List.of(
                        new PreferredLocationDto("Bengaluru", "Karnataka", "IN", false),
                        new PreferredLocationDto("Hyderabad", "Telangana", "IN", false)
                )
        ));

        // Register Candidate B: Intern, Pune only, SOFTWARE_ENGINEERING_INTERN
        AuthResponse authB = register("candB-" + runId + "@test.com", "Candidate", "B");
        UserProfile profileB = userProfileRepository.findByUserId(authB.user().id()).orElseThrow();
        profileB.setExperienceLevel(ExperienceLevel.INTERN);
        userProfileRepository.save(profileB);
        updatePreferences(authB.accessToken(), new JobPreferencesRequest(
                RemotePreference.ONSITE_ONLY,
                null,
                null,
                "INR",
                (short) 70,
                (short) 0,
                List.of(new PreferredRoleDto(RoleCategory.SOFTWARE_ENGINEERING_INTERN, (short) 1)),
                List.of(new PreferredLocationDto("Pune", "Maharashtra", "IN", false))
        ));

        // Query Candidate A's eligible jobs scoped to this test company
        JsonNode pageA = getEligible(authA.accessToken(), company.getId());
        List<JsonNode> itemsA = new java.util.ArrayList<>();
        pageA.get("content").forEach(itemsA::add);

        assertThat(itemsA).extracting(n -> UUID.fromString(n.get("id").asText()))
                .containsExactlyInAnyOrder(confirmedJob.getId(), partialUnknownJob.getId(), usdJob.getId())
                .doesNotContain(seniorJob.getId(), expiredJob.getId(), internJob.getId());

        JsonNode confirmedNode = itemsA.stream()
                .filter(n -> n.get("id").asText().equals(confirmedJob.getId().toString()))
                .findFirst().orElseThrow();
        assertThat(confirmedNode.get("eligibilityStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(confirmedNode.get("unknownCriteria")).isEmpty();

        JsonNode partialNode = itemsA.stream()
                .filter(n -> n.get("id").asText().equals(partialUnknownJob.getId().toString()))
                .findFirst().orElseThrow();
        assertThat(partialNode.get("eligibilityStatus").asText()).isEqualTo("PARTIAL_UNKNOWN");
        assertThat(partialNode.get("unknownCriteria").toString())
                .contains("WORK_MODE_UNSPECIFIED", "EXPERIENCE_UNSPECIFIED", "SALARY_UNSPECIFIED");

        JsonNode usdNode = itemsA.stream()
                .filter(n -> n.get("id").asText().equals(usdJob.getId().toString()))
                .findFirst().orElseThrow();
        assertThat(usdNode.get("eligibilityStatus").asText()).isEqualTo("PARTIAL_UNKNOWN");
        assertThat(usdNode.get("unknownCriteria").toString()).contains("SALARY_CURRENCY_MISMATCH");

        // Query Candidate B's eligible jobs — strict user isolation
        JsonNode pageB = getEligible(authB.accessToken(), company.getId());
        List<JsonNode> itemsB = new java.util.ArrayList<>();
        pageB.get("content").forEach(itemsB::add);

        assertThat(itemsB).extracting(n -> UUID.fromString(n.get("id").asText()))
                .containsExactly(internJob.getId());
    }

    private AuthResponse register(String email, String firstName, String lastName) {
        ResponseEntity<AuthResponse> resp = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest(email, "Str0ngPass!123", firstName, lastName),
                AuthResponse.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return resp.getBody();
    }

    private void updatePreferences(String token, JobPreferencesRequest req) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> resp = restTemplate.exchange(
                "/api/v1/profile/preferences",
                HttpMethod.PUT,
                new HttpEntity<>(req, headers),
                String.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private JsonNode getEligible(String token, UUID companyId) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        ResponseEntity<String> resp = restTemplate.exchange(
                "/api/v1/jobs/eligible?companyIds=" + companyId + "&page=0&size=20&sort=postedAt,desc",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return objectMapper.readTree(resp.getBody());
    }

    private Company createCompany(String suffix) {
        Company c = new Company();
        c.setSlug("elig-co-" + suffix);
        c.setName("Eligible Co " + suffix);
        c.setNormalizedName("eligible co " + suffix);
        c.setOfficialWebsite("https://elig-" + suffix + ".com");
        c.setNormalizedDomain("elig-" + suffix + ".com");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCountryCode("IN");
        c.setHeadquartersLocation("Bengaluru, IN");
        c.setCompanySizeCategory(CompanySizeCategory.LARGE);
        c.setVerificationStatus(CompanyVerificationStatus.VERIFIED);
        c.setActive(true);
        return companyRepository.save(c);
    }

    private Job createJob(
            Company company,
            String title,
            RoleCategory roleCategory,
            WorkMode workMode,
            JobEmploymentType employmentType,
            JobStatus status,
            BigDecimal expMin,
            BigDecimal expMax,
            BigDecimal salMin,
            BigDecimal salMax,
            String currency,
            String rawLoc,
            String city,
            boolean remote
    ) throws Exception {
        String url = "https://boards.example.com/" + UUID.randomUUID();
        Job job = new Job();
        job.setCompany(company);
        job.setCanonicalUrl(url);
        job.setCanonicalUrlHash(sha256(url));
        job.setDedupFingerprint(sha256(company.getId() + "|" + title.toLowerCase()));
        job.setTitle(title);
        job.setNormalizedTitle(title.toLowerCase());
        job.setRoleCategory(roleCategory);
        job.setWorkMode(workMode);
        job.setEmploymentType(employmentType);
        job.setStatus(status);
        job.setExperienceMinYears(expMin);
        job.setExperienceMaxYears(expMax);
        job.setSalaryMin(salMin);
        job.setSalaryMax(salMax);
        job.setSalaryCurrency(currency);
        job.setDescription("Job description for " + title);
        Instant now = Instant.now();
        job.setPostedAt(now);
        job.setFirstSeenAt(now);
        job.setLastSeenAt(now);
        job = jobRepository.save(job);

        JobLocation loc = new JobLocation();
        loc.setJob(job);
        loc.setRawLocationText(rawLoc);
        loc.setCity(city);
        loc.setCountryCode("IN");
        loc.setRemote(remote);
        jobLocationRepository.save(loc);
        return job;
    }

    private static String sha256(String input) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(hash);
    }
}
