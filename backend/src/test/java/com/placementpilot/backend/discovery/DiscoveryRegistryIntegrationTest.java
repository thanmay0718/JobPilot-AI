package com.placementpilot.backend.discovery;

import com.placementpilot.backend.company.dto.CompanyImportSummaryResponse;
import com.placementpilot.backend.company.dto.CompanyRequest;
import com.placementpilot.backend.company.dto.CompanyResponse;
import com.placementpilot.backend.company.dto.CompanySourceDtos.CompanySourceRequest;
import com.placementpilot.backend.company.dto.CompanySourceDtos.CompanySourceResponse;
import com.placementpilot.backend.company.dto.CompanySourceDtos.StatusToggleRequest;
import com.placementpilot.backend.company.dto.DiscoveryOverviewResponse;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.job.dto.JobSourceDtos.JobSourceHealthSummary;
import com.placementpilot.backend.job.dto.JobSourceDtos.JobSourceRequest;
import com.placementpilot.backend.job.dto.JobSourceDtos.JobSourceResponse;
import com.placementpilot.backend.job.entity.JobSourceCategory;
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
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for Company Registry, CSV Seed Importer, JobSource Registry,
 * Discovery Overview, and ADMIN RBAC enforcement.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class DiscoveryRegistryIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Test
    void enforcesAdminRbacOnDiscoveryEndpoints() {
        assertThat(restTemplate.getForEntity("/api/v1/admin/companies", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        String userToken = registerUserAndGetToken("user-" + UUID.randomUUID() + "@example.com");
        assertThat(exchange("/api/v1/admin/companies", HttpMethod.GET, null, userToken, String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange("/api/v1/admin/discovery/overview", HttpMethod.GET, null, userToken, String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(exchange("/api/v1/admin/job-sources", HttpMethod.GET, null, userToken, String.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void companyRegistryCsvImporterAndJobSourceLifecycle() {
        String adminToken = registerAdminAndGetToken("admin-" + UUID.randomUUID() + "@example.com");
        String suffix = UUID.randomUUID().toString().substring(0, 6);

        // 1. Create, duplicate-check, update, deactivate/reactivate company
        CompanyRequest createReq = new CompanyRequest(
                "acme-" + suffix,
                "Acme Tech " + suffix,
                "https://www.acme-" + suffix + ".example.com",
                "https://careers.acme-" + suffix + ".example.com",
                CompanyIndustry.SAAS_ENTERPRISE,
                "Enterprise cloud tooling",
                "IN",
                "Bengaluru, IN",
                CompanySizeCategory.MID_SIZE,
                CompanyVerificationStatus.VERIFIED,
                50
        );
        ResponseEntity<CompanyResponse> created = exchange(
                "/api/v1/admin/companies", HttpMethod.POST, createReq, adminToken, CompanyResponse.class
        );
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID companyId = created.getBody().id();
        assertThat(created.getBody().normalizedDomain()).isEqualTo("acme-" + suffix + ".example.com");
        assertThat(created.getBody().manualOverride()).isTrue();

        assertThat(exchange("/api/v1/admin/companies", HttpMethod.POST, createReq, adminToken, String.class).getStatusCode())
                .isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<CompanyResponse> deactivated = exchange(
                "/api/v1/admin/companies/" + companyId + "/status",
                HttpMethod.PATCH,
                new StatusToggleRequest(false),
                adminToken,
                CompanyResponse.class
        );
        assertThat(deactivated.getBody().active()).isFalse();

        // 2. CSV Import: invalid header rejected
        ResponseEntity<String> badCsv = uploadCsv(
                "/api/v1/admin/companies/import/preview",
                "wrong_header,only\n1,2\n",
                adminToken,
                String.class
        );
        assertThat(badCsv.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // 3. CSV Dry-Run Preview & Live Idempotent Import (also tests manual override preservation!)
        String csvPayload = """
                company_id,company_name,official_website,careers_url,country,headquarters_location,industry,company_size_category,supported_roles,ats_platform,ats_tenant_identifier,job_source_type,source_url,verification_status,last_verified_at,is_active
                acme-%s,Acme Overwrite Attempt,https://acme-%s.example.com,https://other.example.com,IN,Pune,FINTECH,STARTUP,SDE / Software Engineer,unknown,,UNKNOWN,https://other.example.com,PENDING_VERIFICATION,,true
                seedco-%s,SeedCo India,https://www.seedco-%s.example.com,https://boards.greenhouse.io/seedco,IN,"Bengaluru, IN",FINTECH,STARTUP,SDE / Software Engineer|Java Backend Developer,greenhouse,seedco,ATS_API,https://boards.greenhouse.io/seedco,VERIFIED,2026-12-01,true
                seedco-%s,SeedCo Dup,https://seedco-%s.example.com,https://boards.greenhouse.io/seedco,IN,"Bengaluru, IN",FINTECH,STARTUP,SDE / Software Engineer,greenhouse,seedco,ATS_API,https://boards.greenhouse.io/seedco,VERIFIED,2026-12-01,true
                badrow-%s,Bad Row,not-a-url,,IN,Delhi,FINTECH,STARTUP,SDE / Software Engineer,unknown,,UNKNOWN,https://bad.example.com,PENDING_VERIFICATION,,true
                """.formatted(suffix, suffix, suffix, suffix, suffix, suffix, suffix);

        ResponseEntity<CompanyImportSummaryResponse> preview = uploadCsv(
                "/api/v1/admin/companies/import/preview", csvPayload, adminToken, CompanyImportSummaryResponse.class
        );
        assertThat(preview.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(preview.getBody().dryRun()).isTrue();
        assertThat(preview.getBody().totalRows()).isEqualTo(4);
        assertThat(preview.getBody().validRows()).isEqualTo(2);
        assertThat(preview.getBody().skippedDuplicates()).isEqualTo(1);
        assertThat(preview.getBody().invalidRows()).isEqualTo(1);
        assertThat(preview.getBody().rowErrors()).hasSize(1);

        ResponseEntity<CompanyImportSummaryResponse> imported = uploadCsv(
                "/api/v1/admin/companies/import", csvPayload, adminToken, CompanyImportSummaryResponse.class
        );
        assertThat(imported.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(imported.getBody().dryRun()).isFalse();
        assertThat(imported.getBody().insertedCompanies()).isEqualTo(1);
        assertThat(imported.getBody().updatedCompanies()).isEqualTo(1);

        // Manually verified Acme must NOT be overwritten by lower-confidence seed row
        CompanyResponse acmeAfter = exchange("/api/v1/admin/companies/" + companyId, HttpMethod.GET, null, adminToken, CompanyResponse.class).getBody();
        assertThat(acmeAfter.name()).isEqualTo("Acme Tech " + suffix);

        // Idempotent second import updates existing instead of inserting duplicates
        ResponseEntity<CompanyImportSummaryResponse> reimported = uploadCsv(
                "/api/v1/admin/companies/import", csvPayload, adminToken, CompanyImportSummaryResponse.class
        );
        assertThat(reimported.getBody().insertedCompanies()).isZero();
        assertThat(reimported.getBody().updatedCompanies()).isEqualTo(2);

        // 4. Company Source & JobSource Registry & Discovery Overview
        CompanySourceRequest csReq = new CompanySourceRequest(
                AtsPlatform.GREENHOUSE, "acme", JobSourceType.ATS_API, "https://boards.greenhouse.io/acme-" + suffix, true, 10
        );
        ResponseEntity<CompanySourceResponse> csRes = exchange(
                "/api/v1/admin/companies/" + companyId + "/sources", HttpMethod.POST, csReq, adminToken, CompanySourceResponse.class
        );
        assertThat(csRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        JobSourceRequest jsReq = new JobSourceRequest(
                "GH_ACME_" + suffix.toUpperCase(),
                "Greenhouse Acme " + suffix,
                JobSourceCategory.ATS_PLATFORM,
                "https://boards-api.greenhouse.io/v1/boards/acme-" + suffix,
                csRes.getBody().id(),
                AtsPlatform.GREENHOUSE,
                JobSourceType.ATS_API,
                10, 30, 2, 60,
                "{\"mode\":\"public_board\"}"
        );
        ResponseEntity<JobSourceResponse> jsRes = exchange(
                "/api/v1/admin/job-sources", HttpMethod.POST, jsReq, adminToken, JobSourceResponse.class
        );
        assertThat(jsRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<JobSourceHealthSummary[]> healthRes = exchange(
                "/api/v1/admin/job-sources/health", HttpMethod.GET, null, adminToken, JobSourceHealthSummary[].class
        );
        assertThat(healthRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(healthRes.getBody()).isNotEmpty();

        ResponseEntity<DiscoveryOverviewResponse> overview = exchange(
                "/api/v1/admin/discovery/overview", HttpMethod.GET, null, adminToken, DiscoveryOverviewResponse.class
        );
        assertThat(overview.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(overview.getBody().totalCompanies()).isGreaterThanOrEqualTo(2);
    }

    private String registerUserAndGetToken(String email) {
        RegisterRequest req = new RegisterRequest(email, "StrongPass@123", "Regular", "User");
        ResponseEntity<AuthResponse> res = restTemplate.postForEntity("/api/v1/auth/register", req, AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return res.getBody().accessToken();
    }

    private String registerAdminAndGetToken(String email) {
        registerUserAndGetToken(email);
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        Role adminRole = roleRepository.findByName("ADMIN").orElseGet(() -> {
            Role role = new Role();
            role.setName("ADMIN");
            role.setDescription("Administrator role");
            return roleRepository.save(role);
        });
        UserRole ur = new UserRole();
        ur.setUser(user);
        ur.setRole(adminRole);
        userRoleRepository.save(ur);

        ResponseEntity<AuthResponse> login = restTemplate.postForEntity(
                "/api/v1/auth/login", new LoginRequest(email, "StrongPass@123"), AuthResponse.class
        );
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        return login.getBody().accessToken();
    }

    private <T> ResponseEntity<T> exchange(String url, HttpMethod method, Object body, String token, Class<T> responseType) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return restTemplate.exchange(url, method, new HttpEntity<>(body, headers), responseType);
    }

    private <T> ResponseEntity<T> uploadCsv(String url, String csvContent, String token, Class<T> responseType) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        ByteArrayResource resource = new ByteArrayResource(csvContent.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return "companies.csv";
            }
        };
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", resource);
        return restTemplate.exchange(url, HttpMethod.POST, new HttpEntity<>(body, headers), responseType);
    }
}
