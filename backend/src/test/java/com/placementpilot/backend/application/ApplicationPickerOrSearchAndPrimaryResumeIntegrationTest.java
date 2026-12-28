package com.placementpilot.backend.application;

import com.placementpilot.backend.application.dto.ApplicationDtos.CreateApplicationRequest;
import com.placementpilot.backend.application.service.ApplicationTrackingService;
import com.placementpilot.backend.application.service.ApplicationTrackingService.ApplicationFilterCriteria;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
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
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeCollection;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.ResumeCollectionRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.profile.service.ResumeService;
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
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ApplicationPickerOrSearchAndPrimaryResumeIntegrationTest {

    @Autowired private ApplicationTrackingService trackingService;
    @Autowired private ResumeService resumeService;
    @Autowired private ResumeRepository resumeRepository;
    @Autowired private ResumeCollectionRepository resumeCollectionRepository;
    @Autowired private UserProfileRepository userProfileRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;

    @Test
    void qSearchMatchesByJobTitleOrReferenceAcross500Applications() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User user = createUser("orsearch-" + s);
        Company company = createCompany("GenericCorp-" + s);

        for (int i = 0; i < 500; i++) {
            String title = i == 437 ? "UniquePlatformArchitect-" + s : "Software Engineer " + i;
            String ref = i == 112 ? "REQ-SPECIAL-" + s : "REF-" + i;
            Job job = createJob(company, title, s + "-" + i);
            trackingService.createApplication(user.getId(),
                    new CreateApplicationRequest(job.getId(), null, null, null, "COMPANY_PORTAL", ref, null, null));
        }

        // Search by JOB TITLE even though company name does NOT contain the term
        var byTitle = trackingService.listApplications(
                user.getId(),
                new ApplicationFilterCriteria(null, null, null, null, null, null, null, null, null, null, null, null, null,
                        "UniquePlatformArchitect-" + s),
                PageRequest.of(0, 20)
        );
        assertThat(byTitle.getTotalElements()).isEqualTo(1);
        assertThat(byTitle.getContent().get(0).snapshotJobTitle()).contains("UniquePlatformArchitect");

        // Search by REFERENCE NUMBER
        var byRef = trackingService.listApplications(
                user.getId(),
                new ApplicationFilterCriteria(null, null, null, null, null, null, null, null, null, null, null, null, null,
                        "REQ-SPECIAL-" + s),
                PageRequest.of(0, 20)
        );
        assertThat(byRef.getTotalElements()).isEqualTo(1);
        assertThat(byRef.getContent().get(0).referenceNumber()).isEqualTo("REQ-SPECIAL-" + s);
    }

    @Test
    void setPrimaryEnforcesSinglePrimaryIdempotencyAndStrictOwnership() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User owner = createUser("prim-owner-" + s);
        User other = createUser("prim-other-" + s);

        Resume r1 = createResume(owner, "resume-a-" + s + ".pdf", true);
        Resume r2 = createResume(owner, "resume-b-" + s + ".pdf", false);

        var switched = resumeService.setPrimary(owner.getId(), r2.getId());
        assertThat(switched.primary()).isTrue();
        assertThat(resumeRepository.findById(r1.getId()).orElseThrow().isPrimary()).isFalse();
        assertThat(resumeRepository.findById(r2.getId()).orElseThrow().isPrimary()).isTrue();

        // Idempotent repeat
        assertThat(resumeService.setPrimary(owner.getId(), r2.getId()).primary()).isTrue();

        // Cross-user rejected with 404
        assertThatThrownBy(() -> resumeService.setPrimary(other.getId(), r1.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private Resume createResume(User user, String fileName, boolean primary) throws Exception {
        ResumeCollection col = new ResumeCollection();
        col.setUser(user);
        col.setDisplayName(fileName);
        col.setNextVersionNumber(2);
        col = resumeCollectionRepository.saveAndFlush(col);

        Resume r = new Resume();
        r.setUser(user);
        r.setCollection(col);
        r.setDisplayName(fileName);
        r.setVersionNumber(1);
        r.setFileName(fileName);
        r.setContentType("application/pdf");
        r.setFileSizeBytes(1024L);
        r.setStorageProvider(ResumeStorageProvider.LOCAL);
        r.setStorageKey("test/" + fileName);
        r.setChecksumSha256(sha256(fileName));
        r.setPrimary(primary);
        r.setParseStatus(ResumeParseStatus.PARSED);
        return resumeRepository.saveAndFlush(r);
    }

    private User createUser(String prefix) {
        User u = new User();
        u.setEmail(prefix + "@example.com");
        u.setPasswordHash("hashed");
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        u = userRepository.saveAndFlush(u);
        UserProfile p = new UserProfile();
        p.setUser(u);
        p.setFullName("Test " + prefix);
        userProfileRepository.saveAndFlush(p);
        return u;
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

    private Job createJob(Company company, String title, String unique) throws Exception {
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
        j.setDescription("Synthetic job " + unique);
        j.setStatus(JobStatus.ACTIVE);
        j.setFirstSeenAt(Instant.now());
        j.setLastSeenAt(Instant.now());
        return jobRepository.saveAndFlush(j);
    }

    private static String sha256(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }
}
