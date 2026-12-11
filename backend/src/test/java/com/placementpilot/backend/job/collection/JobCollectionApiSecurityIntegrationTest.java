package com.placementpilot.backend.job.collection;

import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.job.collection.http.ProviderHttpClient;
import com.placementpilot.backend.job.dto.JobCollectionDtos.CollectionRunResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.ExpireStaleResponse;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import com.placementpilot.backend.user.dto.AuthResponse;
import com.placementpilot.backend.user.dto.LoginRequest;
import com.placementpilot.backend.user.dto.RegisterRequest;
import com.placementpilot.backend.user.entity.Role;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.entity.UserRole;
import com.placementpilot.backend.user.repository.RoleRepository;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.repository.UserRoleRepository;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class JobCollectionApiSecurityIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private CompanySourceRepository companySourceRepository;

    @Autowired
    private JobSourceRepository jobSourceRepository;

    @Autowired
    private JobRepository jobRepository;

    @MockitoBean
    private ProviderHttpClient providerHttpClient;

    @Test
    void enforcesRbacAndExposesSafeUserJobDiscovery() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        String userToken = registerUserAndGetToken("seeker-" + suffix + "@example.com");
        String adminToken = registerAdminAndGetToken("admin-" + suffix + "@example.com");

        JobSource source = createGreenhouseSource("api-" + suffix);

        // Unauthenticated -> 401
        assertThat(restTemplate.getForEntity("/api/v1/jobs", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        // USER cannot invoke admin discovery or admin job endpoints -> 403
        assertThat(exchange("/api/v1/admin/discovery/runs", HttpMethod.GET, null, userToken, String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange("/api/v1/admin/discovery/sources/" + source.getId() + "/collect",
                HttpMethod.POST, null, userToken, String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange("/api/v1/admin/jobs", HttpMethod.GET, null, userToken, String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        // Mock Greenhouse payload
        String ghBody = """
                {
                  "jobs": [
                    {
                      "id": 9001,
                      "title": "Java Backend Engineer",
                      "updated_at": "2026-12-10T10:00:00Z",
                      "location": {"name": "Bengaluru, India"},
                      "absolute_url": "https://boards.greenhouse.io/api-%s/jobs/9001",
                      "content": "<p>Spring Boot + PostgreSQL</p>"
                    }
                  ]
                }
                """.formatted(suffix);
        when(providerHttpClient.get(any(URI.class), anyInt()))
                .thenReturn(new ProviderHttpClient.ProviderHttpResponse(200, ghBody, 10L));

        // ADMIN triggers async collection -> 202 Accepted
        ResponseEntity<CollectionRunResponse> triggerResp = exchange(
                "/api/v1/admin/discovery/sources/" + source.getId() + "/collect",
                HttpMethod.POST, null, adminToken, CollectionRunResponse.class);
        assertThat(triggerResp.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(triggerResp.getBody()).isNotNull();
        UUID runId = triggerResp.getBody().id();

        // Poll run until completed (up to 3s)
        CollectionRunResponse runStatus = null;
        for (int i = 0; i < 30; i++) {
            ResponseEntity<CollectionRunResponse> r = exchange(
                    "/api/v1/admin/discovery/runs/" + runId,
                    HttpMethod.GET, null, adminToken, CollectionRunResponse.class);
            runStatus = r.getBody();
            if (runStatus != null && !"RUNNING".equals(runStatus.status().name())) {
                break;
            }
            Thread.sleep(100);
        }
        assertThat(runStatus).isNotNull();
        assertThat(runStatus.status().name()).isEqualTo("COMPLETED");
        assertThat(runStatus.newJobs()).isEqualTo(1);

        // ADMIN inspects source status, runs, jobs, observations, duplicates
        assertThat(exchange("/api/v1/admin/discovery/sources/" + source.getId() + "/status",
                HttpMethod.GET, null, adminToken, String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(exchange("/api/v1/admin/jobs/duplicates",
                HttpMethod.GET, null, adminToken, String.class).getStatusCode()).isEqualTo(HttpStatus.OK);

        // USER searches /api/v1/jobs and does NOT see rawPayload or admin metadata
        ResponseEntity<String> publicList = exchange(
                "/api/v1/jobs?q=Java&location=Bengaluru",
                HttpMethod.GET, null, userToken, String.class);
        assertThat(publicList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(publicList.getBody()).contains("Java Backend Engineer");
        assertThat(publicList.getBody()).doesNotContain("rawPayload");
        assertThat(publicList.getBody()).doesNotContain("dedupFingerprint");

        ResponseEntity<String> filtersResp = exchange(
                "/api/v1/jobs/filters", HttpMethod.GET, null, userToken, String.class);
        assertThat(filtersResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(filtersResp.getBody()).contains("FULL_TIME");

        // Mark job stale and run ADMIN expire-stale -> expired job hidden from USER
        Job persisted = jobRepository.findAll().stream()
                .filter(j -> j.getTitle().equals("Java Backend Engineer"))
                .findFirst().orElseThrow();
        persisted.setLastSeenAt(Instant.now().minus(80, ChronoUnit.HOURS));
        jobRepository.save(persisted);

        ResponseEntity<ExpireStaleResponse> expireResp = exchange(
                "/api/v1/admin/jobs/expire-stale",
                HttpMethod.POST, null, adminToken, ExpireStaleResponse.class);
        assertThat(expireResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(expireResp.getBody().expiredCount()).isGreaterThanOrEqualTo(1);

        assertThat(jobRepository.findById(persisted.getId()).orElseThrow().getStatus())
                .isEqualTo(JobStatus.EXPIRED);
        assertThat(exchange("/api/v1/jobs/" + persisted.getId(),
                HttpMethod.GET, null, userToken, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private JobSource createGreenhouseSource(String code) {
        Company c = new Company();
        c.setSlug("co-" + code);
        c.setName("Co " + code);
        c.setNormalizedName(("Co " + code).toLowerCase());
        c.setOfficialWebsite("https://" + code + ".example.com");
        c.setNormalizedDomain(code + ".example.com");
        c.setIndustry(com.placementpilot.backend.company.entity.CompanyIndustry.values()[0]);
        c.setHeadquartersLocation("Bengaluru, India");
        c.setCountryCode("IN");
        c.setCompanySizeCategory(CompanySizeCategory.STARTUP);
        c.setVerificationStatus(CompanyVerificationStatus.VERIFIED);
        c = companyRepository.save(c);

        CompanySource cs = new CompanySource();
        cs.setCompany(c);
        cs.setJobSourceType(JobSourceType.ATS_API);
        cs.setAtsPlatform(AtsPlatform.GREENHOUSE);
        cs.setSourceUrl("https://boards.greenhouse.io/" + code);
        cs.setAtsTenantIdentifier("tenant-" + code.replaceAll("[^A-Za-z0-9_-]", ""));
        cs = companySourceRepository.save(cs);

        JobSource js = new JobSource();
        js.setSourceCode(code);
        js.setSourceName("Source " + code);
        js.setSourceCategory(JobSourceCategory.ATS_PLATFORM);
        js.setAtsPlatform(AtsPlatform.GREENHOUSE);
        js.setSourceType(JobSourceType.ATS_API);
        js.setCompanySource(cs);
        js.setActive(true);
        js.setRateLimitPerMinute(6000);
        return jobSourceRepository.save(js);
    }

    private String registerUserAndGetToken(String email) {
        RegisterRequest req = new RegisterRequest(email, "StrongPass#123", "Test", "User");
        ResponseEntity<AuthResponse> resp = restTemplate.postForEntity("/api/v1/auth/register", req, AuthResponse.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return resp.getBody().accessToken();
    }

    private String registerAdminAndGetToken(String email) {
        registerUserAndGetToken(email);
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        Role adminRole = roleRepository.findByName("ADMIN").orElseThrow();
        UserRole ur = new UserRole();
        ur.setUser(user);
        ur.setRole(adminRole);
        userRoleRepository.save(ur);
        ResponseEntity<AuthResponse> loginResp = restTemplate.postForEntity(
                "/api/v1/auth/login", new LoginRequest(email, "StrongPass#123"), AuthResponse.class);
        assertThat(loginResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        return loginResp.getBody().accessToken();
    }

    private <T> ResponseEntity<T> exchange(String path, HttpMethod method, Object body, String token, Class<T> type) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(path, method, new HttpEntity<>(body, headers), type);
    }
}
