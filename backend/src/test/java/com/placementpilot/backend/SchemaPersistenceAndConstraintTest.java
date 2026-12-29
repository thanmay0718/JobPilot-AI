package com.placementpilot.backend;

import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.application.entity.ApplicationActorType;
import com.placementpilot.backend.application.entity.ApplicationEvent;
import com.placementpilot.backend.application.repository.ApplicationEventRepository;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.auth.entity.RefreshToken;
import com.placementpilot.backend.auth.repository.RefreshTokenRepository;
import com.placementpilot.backend.common.model.AcademicScoreScale;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.company.entity.AtsPlatform;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanySource;
import com.placementpilot.backend.company.entity.CompanyTag;
import com.placementpilot.backend.company.entity.CompanyTagType;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.entity.JobSourceType;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.company.repository.CompanySourceRepository;
import com.placementpilot.backend.company.repository.CompanyTagRepository;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobSkill;
import com.placementpilot.backend.job.entity.JobSource;
import com.placementpilot.backend.job.entity.JobSourceCategory;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.SkillRequirementType;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSkillRepository;
import com.placementpilot.backend.job.repository.JobSourceRecordRepository;
import com.placementpilot.backend.job.repository.JobSourceRepository;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.entity.MatchingAlgorithmVersion;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import com.placementpilot.backend.matching.repository.MatchingAlgorithmVersionRepository;
import com.placementpilot.backend.notification.entity.DeliveryStatus;
import com.placementpilot.backend.notification.entity.Notification;
import com.placementpilot.backend.notification.entity.NotificationChannel;
import com.placementpilot.backend.notification.entity.NotificationDeliveryLog;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.entity.NotificationType;
import com.placementpilot.backend.notification.repository.NotificationDeliveryLogRepository;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.profile.entity.Education;
import com.placementpilot.backend.profile.entity.EmploymentType;
import com.placementpilot.backend.profile.entity.ExperienceLevel;
import com.placementpilot.backend.profile.entity.Project;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.entity.WorkExperience;
import com.placementpilot.backend.profile.repository.EducationRepository;
import com.placementpilot.backend.profile.repository.ProjectRepository;
import com.placementpilot.backend.profile.entity.ResumeCollection;
import com.placementpilot.backend.profile.repository.ResumeCollectionRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.profile.repository.WorkExperienceRepository;
import com.placementpilot.backend.skill.entity.JobPreference;
import com.placementpilot.backend.skill.entity.PreferredLocation;
import com.placementpilot.backend.skill.entity.PreferredRole;
import com.placementpilot.backend.skill.entity.RemotePreference;
import com.placementpilot.backend.skill.entity.Skill;
import com.placementpilot.backend.skill.entity.SkillCategory;
import com.placementpilot.backend.skill.entity.SkillProficiencyLevel;
import com.placementpilot.backend.skill.entity.UserSkill;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.skill.repository.PreferredLocationRepository;
import com.placementpilot.backend.skill.repository.PreferredRoleRepository;
import com.placementpilot.backend.skill.repository.SkillRepository;
import com.placementpilot.backend.skill.repository.UserSkillRepository;
import com.placementpilot.backend.user.entity.AccountStatus;
import com.placementpilot.backend.user.entity.Role;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.entity.UserRole;
import com.placementpilot.backend.user.repository.RoleRepository;
import com.placementpilot.backend.user.repository.UserRepository;
import com.placementpilot.backend.user.repository.UserRoleRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies entity mappings, UUID/enum/timestamp persistence, and database constraints across all 30 tables.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class SchemaPersistenceAndConstraintTest {

    @Autowired private EntityManager entityManager;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private UserProfileRepository userProfileRepository;
    @Autowired private EducationRepository educationRepository;
    @Autowired private WorkExperienceRepository workExperienceRepository;
    @Autowired private ProjectRepository projectRepository;
    @Autowired private ResumeRepository resumeRepository;
    @Autowired private ResumeCollectionRepository resumeCollectionRepository;
    @Autowired private SkillRepository skillRepository;
    @Autowired private UserSkillRepository userSkillRepository;
    @Autowired private JobPreferenceRepository jobPreferenceRepository;
    @Autowired private PreferredLocationRepository preferredLocationRepository;
    @Autowired private PreferredRoleRepository preferredRoleRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private CompanySourceRepository companySourceRepository;
    @Autowired private CompanyTagRepository companyTagRepository;
    @Autowired private JobSourceRepository jobSourceRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private JobLocationRepository jobLocationRepository;
    @Autowired private JobSkillRepository jobSkillRepository;
    @Autowired private JobSourceRecordRepository jobSourceRecordRepository;
    @Autowired private MatchingAlgorithmVersionRepository matchingAlgorithmVersionRepository;
    @Autowired private JobMatchRepository jobMatchRepository;
    @Autowired private MatchExplanationRepository matchExplanationRepository;
    @Autowired private ApplicationRepository applicationRepository;
    @Autowired private ApplicationEventRepository applicationEventRepository;
    @Autowired private NotificationPreferenceRepository notificationPreferenceRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationDeliveryLogRepository notificationDeliveryLogRepository;

    @Test
    void persistsFull30TableGraphWithUuidEnumsAndUtcTimestamps() {
        User user = createAndSaveUser("candidate@example.com");

        Role role = new Role();
        role.setName("CANDIDATE");
        role.setDescription("Candidate role");
        role = roleRepository.saveAndFlush(role);

        UserRole userRole = new UserRole();
        userRole.setUser(user);
        userRole.setRole(role);
        userRole = userRoleRepository.saveAndFlush(userRole);
        assertThat(userRole.getId()).isNotNull();
        assertThat(userRole.getAssignedAt()).isNotNull();

        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setTokenHash("sha256-refresh-token-1");
        token.setTokenFamilyId(UUID.randomUUID());
        token.setExpiresAt(Instant.now().plusSeconds(3600));
        refreshTokenRepository.saveAndFlush(token);

        UserProfile profile = new UserProfile();
        profile.setUser(user);
        profile.setFullName("Aarav Sharma");
        profile.setCollegeName("IIT Delhi");
        profile.setDegree("B.Tech");
        profile.setBranch("CSE");
        profile.setGraduationYear((short) 2027);
        profile.setAcademicScore(new BigDecimal("8.95"));
        profile.setAcademicScoreType(AcademicScoreScale.CGPA_10);
        profile.setExperienceLevel(ExperienceLevel.FRESHER);
        userProfileRepository.saveAndFlush(profile);

        Education edu = new Education();
        edu.setUser(user);
        edu.setInstitutionName("IIT Delhi");
        edu.setDegree("B.Tech");
        educationRepository.saveAndFlush(edu);

        WorkExperience exp = new WorkExperience();
        exp.setUser(user);
        exp.setCompanyName("Acme Labs");
        exp.setJobTitle("SWE Intern");
        exp.setEmploymentType(EmploymentType.INTERNSHIP);
        exp.setStartDate(LocalDate.of(2026, 5, 1));
        workExperienceRepository.saveAndFlush(exp);

        Project project = new Project();
        project.setUser(user);
        project.setTitle("Distributed Job Crawler");
        projectRepository.saveAndFlush(project);

        ResumeCollection rc = new ResumeCollection();
        rc.setUser(user);
        rc.setDisplayName("resume.pdf");
        rc.setNextVersionNumber(2);
        rc = resumeCollectionRepository.saveAndFlush(rc);

        Resume resume = new Resume();
        resume.setUser(user);
        resume.setCollection(rc);
        resume.setDisplayName("resume.pdf");
        resume.setVersionNumber(1);
        resume.setFileName("resume.pdf");
        resume.setContentType("application/pdf");
        resume.setFileSizeBytes(102400L);
        resume.setStorageProvider(ResumeStorageProvider.LOCAL);
        resume.setStorageKey(user.getId() + "/resume.pdf");
        resume.setChecksumSha256("a".repeat(64));
        resume.setPrimary(true);
        resumeRepository.saveAndFlush(resume);

        Skill skill = skillRepository.findByNormalizedName("java")
                .orElseGet(() -> {
                    Skill created = new Skill();
                    created.setName("Java");
                    created.setNormalizedName("java");
                    created.setCategory(SkillCategory.TECHNICAL);
                    return skillRepository.saveAndFlush(created);
                });

        UserSkill userSkill = new UserSkill();
        userSkill.setUser(user);
        userSkill.setSkill(skill);
        userSkill.setProficiencyLevel(SkillProficiencyLevel.ADVANCED);
        userSkillRepository.saveAndFlush(userSkill);

        JobPreference jobPref = new JobPreference();
        jobPref.setUser(user);
        jobPref.setRemotePreference(RemotePreference.HYBRID);
        jobPref.setMinExpectedSalary(new BigDecimal("1200000.00"));
        jobPreferenceRepository.saveAndFlush(jobPref);

        PreferredLocation prefLoc = new PreferredLocation();
        prefLoc.setUser(user);
        prefLoc.setCity("Bengaluru");
        preferredLocationRepository.saveAndFlush(prefLoc);

        PreferredRole prefRole = new PreferredRole();
        prefRole.setUser(user);
        prefRole.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        preferredRoleRepository.saveAndFlush(prefRole);

        Company company = createAndSaveCompany("razorpay", "razorpay.com");

        CompanySource companySource = new CompanySource();
        companySource.setCompany(company);
        companySource.setAtsPlatform(AtsPlatform.GREENHOUSE);
        companySource.setJobSourceType(JobSourceType.ATS_API);
        companySource.setSourceUrl("https://boards.greenhouse.io/razorpay");
        companySource = companySourceRepository.saveAndFlush(companySource);

        CompanyTag tag = new CompanyTag();
        tag.setCompany(company);
        tag.setTagType(CompanyTagType.SUPPORTED_ROLE);
        tag.setTagValue("JAVA_BACKEND_DEVELOPER");
        companyTagRepository.saveAndFlush(tag);

        JobSource jobSource = createAndSaveJobSource("GREENHOUSE_API");
        Job job = createAndSaveJob(company, "b".repeat(64));

        JobLocation jobLocation = new JobLocation();
        jobLocation.setJob(job);
        jobLocation.setCity("Bengaluru");
        jobLocation.setRawLocationText("Bengaluru, India");
        jobLocationRepository.saveAndFlush(jobLocation);

        JobSkill jobSkill = new JobSkill();
        jobSkill.setJob(job);
        jobSkill.setSkill(skill);
        jobSkill.setRequirementType(SkillRequirementType.REQUIRED);
        jobSkillRepository.saveAndFlush(jobSkill);

        JobSourceRecord sourceRecord = new JobSourceRecord();
        sourceRecord.setJob(job);
        sourceRecord.setJobSource(jobSource);
        sourceRecord.setCompanySource(companySource);
        sourceRecord.setExternalJobId("gh-12345");
        sourceRecord.setOriginalUrl("https://boards.greenhouse.io/razorpay/jobs/12345");
        sourceRecord.setNormalizedUrl("https://boards.greenhouse.io/razorpay/jobs/12345");
        sourceRecord.setContentHash("c".repeat(64));
        sourceRecord.setCollectedAt(Instant.now());
        sourceRecord.setFirstSeenAt(Instant.now());
        sourceRecord.setLastSeenAt(Instant.now());
        jobSourceRecordRepository.saveAndFlush(sourceRecord);

        MatchingAlgorithmVersion algo = new MatchingAlgorithmVersion();
        algo.setVersionCode("v1.0.0");
        algo.setDescription("Initial weighted matcher");
        algo = matchingAlgorithmVersionRepository.saveAndFlush(algo);

        JobMatch oldMatch = createAndSaveMatch(user, job, algo, new BigDecimal("82.50"), false);
        JobMatch latestMatch = createAndSaveMatch(user, job, algo, new BigDecimal("88.00"), true);

        MatchExplanation explanation = new MatchExplanation();
        explanation.setJobMatch(latestMatch);
        explanation.setSummary("Strong Java and Spring Boot alignment.");
        matchExplanationRepository.saveAndFlush(explanation);

        Application application = new Application();
        application.setUser(user);
        application.setJob(job);
        application.setJobMatch(oldMatch);
        application.setApplicationUrl(job.getCanonicalUrl());
        application.setStatus(ApplicationStatus.PENDING_APPROVAL);
        application = applicationRepository.saveAndFlush(application);

        ApplicationEvent event = new ApplicationEvent();
        event.setApplication(application);
        event.setToStatus(ApplicationStatus.PENDING_APPROVAL);
        event.setActorType(ApplicationActorType.SYSTEM);
        applicationEventRepository.saveAndFlush(event);

        NotificationPreference notifPref = new NotificationPreference();
        notifPref.setUser(user);
        notificationPreferenceRepository.saveAndFlush(notifPref);
        assertThat(notifPref.getTimezone()).isEqualTo("Asia/Kolkata");

        Notification notification = new Notification();
        notification.setUser(user);
        notification.setJobMatch(latestMatch);
        notification.setNotificationType(NotificationType.JOB_MATCH_ALERT);
        notification.setTitle("New Match: Java Backend Engineer");
        notification.setBody("88% match at Razorpay");
        notification.setIdempotencyKey("notif-" + UUID.randomUUID());
        notification = notificationRepository.saveAndFlush(notification);

        NotificationDeliveryLog deliveryLog = new NotificationDeliveryLog();
        deliveryLog.setNotification(notification);
        deliveryLog.setChannel(NotificationChannel.EMAIL);
        deliveryLog.setDeliveryStatus(DeliveryStatus.SENT);
        deliveryLog.setIdempotencyKey("delivery-" + UUID.randomUUID());
        deliveryLog.setSentAt(Instant.now());
        notificationDeliveryLogRepository.saveAndFlush(deliveryLog);

        assertThat(jobMatchRepository.findByUserIdAndJobIdAndLatestTrue(user.getId(), job.getId())).isPresent();
        assertThat(jobMatchRepository.findByUserIdAndJobIdOrderByGeneratedAtDesc(user.getId(), job.getId())).hasSize(2);
    }

    @Test
    void rejectsDuplicateUserRoleAssignment() {
        User user = createAndSaveUser("dup-role@example.com");
        Role role = new Role();
        role.setName("CANDIDATE_DUP_TEST");
        role = roleRepository.saveAndFlush(role);

        UserRole first = new UserRole();
        first.setUser(user);
        first.setRole(role);
        userRoleRepository.saveAndFlush(first);

        UserRole duplicate = new UserRole();
        duplicate.setUser(user);
        duplicate.setRole(role);

        assertThatThrownBy(() -> userRoleRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicateSourceExternalJobIdAndCanonicalUrlHash() {
        Company company = createAndSaveCompany("flipkart", "flipkart.com");
        JobSource source = createAndSaveJobSource("LEVER_API");
        Job job1 = createAndSaveJob(company, "d".repeat(64));

        JobSourceRecord r1 = new JobSourceRecord();
        r1.setJob(job1);
        r1.setJobSource(source);
        r1.setExternalJobId("ext-999");
        r1.setOriginalUrl("https://jobs.lever.co/flipkart/ext-999");
        r1.setNormalizedUrl("https://jobs.lever.co/flipkart/ext-999");
        r1.setContentHash("e".repeat(64));
        r1.setCollectedAt(Instant.now());
        r1.setFirstSeenAt(Instant.now());
        r1.setLastSeenAt(Instant.now());
        jobSourceRecordRepository.saveAndFlush(r1);

        JobSourceRecord duplicateSourceRecord = new JobSourceRecord();
        duplicateSourceRecord.setJob(job1);
        duplicateSourceRecord.setJobSource(source);
        duplicateSourceRecord.setExternalJobId("ext-999");
        duplicateSourceRecord.setOriginalUrl("https://jobs.lever.co/flipkart/ext-999");
        duplicateSourceRecord.setNormalizedUrl("https://jobs.lever.co/flipkart/ext-999");
        duplicateSourceRecord.setContentHash("f".repeat(64));
        duplicateSourceRecord.setCollectedAt(Instant.now());
        duplicateSourceRecord.setFirstSeenAt(Instant.now());
        duplicateSourceRecord.setLastSeenAt(Instant.now());

        assertThatThrownBy(() -> jobSourceRecordRepository.saveAndFlush(duplicateSourceRecord))
                .isInstanceOf(DataIntegrityViolationException.class);

        entityManager.clear();

        Job duplicateHashJob = new Job();
        duplicateHashJob.setCompany(company);
        duplicateHashJob.setCanonicalUrl("https://flipkart.com/careers/other");
        duplicateHashJob.setCanonicalUrlHash("d".repeat(64));
        duplicateHashJob.setDedupFingerprint("1".repeat(64));
        duplicateHashJob.setTitle("SDE-1");
        duplicateHashJob.setNormalizedTitle("sde-1");
        duplicateHashJob.setRoleCategory(RoleCategory.SDE_SOFTWARE_ENGINEER);
        duplicateHashJob.setDescription("Backend engineering");
        duplicateHashJob.setFirstSeenAt(Instant.now());
        duplicateHashJob.setLastSeenAt(Instant.now());

        assertThatThrownBy(() -> jobRepository.saveAndFlush(duplicateHashJob))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicateApplicationForSameUserAndJob() {
        User user = createAndSaveUser("dup-app@example.com");
        Company company = createAndSaveCompany("swiggy", "swiggy.com");
        Job job = createAndSaveJob(company, "2".repeat(64));

        Application first = new Application();
        first.setUser(user);
        first.setJob(job);
        first.setApplicationUrl(job.getCanonicalUrl());
        applicationRepository.saveAndFlush(first);

        Application duplicate = new Application();
        duplicate.setUser(user);
        duplicate.setJob(job);
        duplicate.setApplicationUrl(job.getCanonicalUrl());

        assertThatThrownBy(() -> applicationRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsCheckConstraintAndForeignKeyViolations() {
        User user = createAndSaveUser("chk-test@example.com");
        ResumeCollection badRc = new ResumeCollection();
        badRc.setUser(user);
        badRc.setDisplayName("empty.pdf");
        badRc.setNextVersionNumber(2);
        badRc = resumeCollectionRepository.saveAndFlush(badRc);

        Resume invalidResume = new Resume();
        invalidResume.setUser(user);
        invalidResume.setCollection(badRc);
        invalidResume.setDisplayName("empty.pdf");
        invalidResume.setVersionNumber(1);
        invalidResume.setFileName("empty.pdf");
        invalidResume.setContentType("application/pdf");
        invalidResume.setFileSizeBytes(0L);
        invalidResume.setStorageProvider(ResumeStorageProvider.LOCAL);
        invalidResume.setStorageKey("invalid/empty.pdf");
        invalidResume.setChecksumSha256("3".repeat(64));

        assertThatThrownBy(() -> resumeRepository.saveAndFlush(invalidResume))
                .isInstanceOf(DataIntegrityViolationException.class);

        entityManager.clear();

        assertThatThrownBy(() -> {
            entityManager.createNativeQuery(
                    "INSERT INTO user_profiles (id, user_id, full_name) VALUES (:id, :missingUserId, 'Ghost')"
            )
                    .setParameter("id", UUID.randomUUID())
                    .setParameter("missingUserId", UUID.randomUUID())
                    .executeUpdate();
        }).isInstanceOf(Exception.class);
    }

    private User createAndSaveUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("$2a$10$hashedpasswordplaceholder");
        user.setAccountStatus(AccountStatus.ACTIVE);
        return userRepository.saveAndFlush(user);
    }

    private Company createAndSaveCompany(String slug, String domain) {
        Company company = new Company();
        company.setSlug(slug);
        company.setName(slug.toUpperCase());
        company.setOfficialWebsite("https://" + domain);
        company.setNormalizedDomain(domain);
        company.setIndustry(CompanyIndustry.FINTECH);
        company.setHeadquartersLocation("Bengaluru, IN");
        company.setCompanySizeCategory(CompanySizeCategory.LARGE);
        company.setVerificationStatus(CompanyVerificationStatus.VERIFIED);
        return companyRepository.saveAndFlush(company);
    }

    private JobSource createAndSaveJobSource(String code) {
        JobSource source = new JobSource();
        source.setSourceCode(code);
        source.setSourceName(code);
        source.setSourceCategory(JobSourceCategory.ATS_PLATFORM);
        return jobSourceRepository.saveAndFlush(source);
    }

    private Job createAndSaveJob(Company company, String urlHash) {
        Job job = new Job();
        job.setCompany(company);
        job.setCanonicalUrl("https://careers.example.com/" + urlHash.substring(0, 8));
        job.setCanonicalUrlHash(urlHash);
        job.setDedupFingerprint("9".repeat(64));
        job.setTitle("Java Backend Developer");
        job.setNormalizedTitle("java backend developer");
        job.setRoleCategory(RoleCategory.JAVA_BACKEND_DEVELOPER);
        job.setWorkMode(WorkMode.HYBRID);
        job.setEmploymentType(JobEmploymentType.FULL_TIME);
        job.setDescription("Build scalable Spring Boot services.");
        job.setStatus(JobStatus.ACTIVE);
        Instant now = Instant.now();
        job.setFirstSeenAt(now);
        job.setLastSeenAt(now);
        return jobRepository.saveAndFlush(job);
    }

    private JobMatch createAndSaveMatch(
            User user,
            Job job,
            MatchingAlgorithmVersion algo,
            BigDecimal score,
            boolean latest
    ) {
        JobMatch match = new JobMatch();
        match.setUser(user);
        match.setJob(job);
        match.setAlgorithmVersion(algo);
        match.setMatchScore(score);
        match.setSkillMatchScore(score);
        match.setRoleRelevanceScore(score);
        match.setLocationCompatible(true);
        match.setGraduationEligible(true);
        match.setExperienceCompatible(true);
        match.setLatest(latest);
        match.setGeneratedAt(Instant.now());
        return jobMatchRepository.saveAndFlush(match);
    }
}
