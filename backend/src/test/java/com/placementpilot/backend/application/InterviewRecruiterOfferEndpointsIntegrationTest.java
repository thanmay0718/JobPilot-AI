package com.placementpilot.backend.application;

import com.placementpilot.backend.application.dto.ApplicationDtos.CreateApplicationRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.CreateInterviewRoundRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.OfferRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.RecruiterRequest;
import com.placementpilot.backend.application.entity.InterviewMode;
import com.placementpilot.backend.application.entity.InterviewRoundType;
import com.placementpilot.backend.application.entity.OfferDecision;
import com.placementpilot.backend.application.service.ApplicationTrackingService;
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
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class InterviewRecruiterOfferEndpointsIntegrationTest {

    @Autowired private ApplicationTrackingService trackingService;
    @Autowired private UserRepository userRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;

    @Test
    void listAllInterviewsRecruitersAndOffersEnforceStrictOwnershipIsolation() throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        User owner = createUser("iv-owner-" + s);
        User other = createUser("iv-other-" + s);
        Company company = createCompany("CareersCo-" + s);
        Job job = createJob(company, "Software Engineer", s);

        assertThat(trackingService.listAllInterviews(owner.getId())).isEmpty();
        assertThat(trackingService.listAllRecruiters(owner.getId())).isEmpty();
        assertThat(trackingService.listAllOffers(owner.getId())).isEmpty();

        var app = trackingService.createApplication(owner.getId(),
                new CreateApplicationRequest(job.getId(), null, null, null, "COMPANY_PORTAL", null, null, null));

        trackingService.addInterviewRound(owner.getId(), app.id(),
                new CreateInterviewRoundRequest(1, InterviewRoundType.TECHNICAL_INTERVIEW, "Tech Round 1",
                        InterviewMode.ONLINE, Instant.now().plusSeconds(86400), "Asia/Kolkata", 60,
                        "https://meet.example.com/round1", null, "Panelist", "Prep Spring Boot"));

        trackingService.upsertRecruiter(owner.getId(), app.id(),
                new RecruiterRequest("Asha Rao", "Tech Recruiter", company.getName(),
                        "asha@example.com", "+91-9000000001", "https://linkedin.example.com/in/asha",
                        LocalDate.now(), null, "Very responsive"));

        trackingService.upsertOffer(owner.getId(), app.id(),
                new OfferRequest(LocalDate.now(), "Software Engineer", "FULL_TIME", "Bengaluru", "HYBRID",
                        LocalDate.now().plusDays(30), LocalDate.now().plusDays(7),
                        new BigDecimal("1200000"), new BigDecimal("1000000"), new BigDecimal("200000"),
                        null, "INR", OfferDecision.PENDING, null, "Great team"));

        assertThat(trackingService.listAllInterviews(owner.getId())).hasSize(1);
        assertThat(trackingService.listAllRecruiters(owner.getId())).hasSize(1);
        assertThat(trackingService.listAllOffers(owner.getId())).hasSize(1);

        // Strict cross-user isolation
        assertThat(trackingService.listAllInterviews(other.getId())).isEmpty();
        assertThat(trackingService.listAllRecruiters(other.getId())).isEmpty();
        assertThat(trackingService.listAllOffers(other.getId())).isEmpty();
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
        j.setDescription("Synthetic job description " + unique);
        j.setStatus(JobStatus.ACTIVE);
        j.setFirstSeenAt(Instant.now());
        j.setLastSeenAt(Instant.now());
        return jobRepository.saveAndFlush(j);
    }

    private static String sha256(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }
}
