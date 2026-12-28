package com.placementpilot.backend.application;

import com.placementpilot.backend.application.dto.ApplicationDtos.SaveJobRequest;
import com.placementpilot.backend.application.service.SavedJobService;
import com.placementpilot.backend.common.exception.BusinessValidationException;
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
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class SavedJobPaginationAndStatusIntegrationTest {

    @Autowired private SavedJobService savedJobService;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;

    @Test
    void paginates500SavedJobsWithoutDuplicatesAndEnforcesBoundedBulkStatusOwnership() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User owner = createUser("owner-" + s);
        User other = createUser("other-" + s);
        Company company = createCompany("Acme-" + s);

        // 0 saved jobs
        assertThat(savedJobService.listSavedJobs(owner.getId(), PageRequest.of(0, 20)).getTotalElements()).isZero();

        List<UUID> jobIds = new ArrayList<>(500);
        for (int i = 0; i < 500; i++) {
            Job job = createJob(company, "Role " + i, s + "-" + i, i == 499 ? JobStatus.EXPIRED : JobStatus.ACTIVE);
            jobIds.add(job.getId());
            savedJobService.saveJob(owner.getId(), new SaveJobRequest(job.getId(), null));
        }

        // Duplicate save is idempotent and does not increase count beyond 500.
        savedJobService.saveJob(owner.getId(), new SaveJobRequest(jobIds.get(0), "updated note"));

        // Walk all pages (size 100 -> 5 pages) and verify zero duplicates and zero missing records.
        Set<UUID> seen = new HashSet<>();
        for (int p = 0; p < 5; p++) {
            var page = savedJobService.listSavedJobs(owner.getId(), PageRequest.of(p, 100));
            assertThat(page.getTotalElements()).isEqualTo(500);
            assertThat(page.getTotalPages()).isEqualTo(5);
            assertThat(page.getContent()).hasSize(100);
            page.getContent().forEach(r -> seen.add(r.jobId()));
        }
        assertThat(seen).hasSize(500).containsExactlyInAnyOrderElementsOf(jobIds);

        // Server-side filter for EXPIRED returns exactly the 1 expired saved job.
        var expiredPage = savedJobService.listSavedJobs(owner.getId(), null, "EXPIRED", null, "saved_desc", PageRequest.of(0, 20));
        assertThat(expiredPage.getTotalElements()).isEqualTo(1);
        assertThat(expiredPage.getContent().get(0).jobId()).isEqualTo(jobIds.get(499));

        // Bounded bulk status lookup enforces ownership and max 100 IDs.
        List<UUID> sample100 = jobIds.subList(0, 100);
        assertThat(savedJobService.findSavedJobIds(owner.getId(), sample100)).hasSize(100);
        assertThat(savedJobService.findSavedJobIds(other.getId(), sample100)).isEmpty();
        assertThatThrownBy(() -> savedJobService.findSavedJobIds(owner.getId(), jobIds.subList(0, 101)))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("100");
    }

    private User createUser(String prefix) {
        User u = new User();
        u.setEmail(prefix + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        return userRepository.saveAndFlush(u);
    }

    private Company createCompany(String name) {
        String slug = name.toLowerCase().replaceAll("[^a-z0-9]+", "-");
        Company c = new Company();
        c.setSlug(slug);
        c.setName(name);
        c.setNormalizedName(name.toLowerCase());
        c.setOfficialWebsite("https://" + slug + ".example.com");
        c.setNormalizedDomain(slug + ".example.com");
        c.setCareersUrl("https://" + slug + ".example.com/careers");
        c.setHeadquartersLocation("Bengaluru, India");
        c.setIndustry(CompanyIndustry.PRODUCT_TECH);
        c.setCompanySizeCategory(CompanySizeCategory.MID_SIZE);
        c.setActive(true);
        return companyRepository.saveAndFlush(c);
    }

    private Job createJob(Company company, String title, String unique, JobStatus status) throws Exception {
        String url = "https://boards.greenhouse.io/test/jobs/" + unique;
        Job j = new Job();
        j.setCompany(company);
        j.setCanonicalUrl(url);
        j.setCanonicalUrlHash(sha256(url));
        j.setDedupFingerprint(sha256("fp-" + unique));
        j.setTitle(title);
        j.setNormalizedTitle(title.toLowerCase());
        j.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        j.setWorkMode(WorkMode.HYBRID);
        j.setEmploymentType(JobEmploymentType.FULL_TIME);
        j.setDescription("Synthetic job description " + unique);
        j.setStatus(status);
        j.setFirstSeenAt(Instant.now());
        j.setLastSeenAt(Instant.now());
        return jobRepository.saveAndFlush(j);
    }

    private static String sha256(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }
}
