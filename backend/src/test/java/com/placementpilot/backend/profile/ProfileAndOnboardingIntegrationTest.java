package com.placementpilot.backend.profile;

import com.placementpilot.backend.common.model.AcademicScoreScale;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.profile.dto.EducationRequest;
import com.placementpilot.backend.profile.dto.EducationResponse;
import com.placementpilot.backend.profile.dto.FullProfileResponse;
import com.placementpilot.backend.profile.dto.OnboardingStatusResponse;
import com.placementpilot.backend.profile.dto.ProfileUpdateRequest;
import com.placementpilot.backend.profile.dto.ProjectRequest;
import com.placementpilot.backend.profile.dto.ProjectResponse;
import com.placementpilot.backend.profile.dto.ResumeResponse;
import com.placementpilot.backend.profile.dto.WorkExperienceRequest;
import com.placementpilot.backend.profile.dto.WorkExperienceResponse;
import com.placementpilot.backend.profile.entity.EmploymentType;
import com.placementpilot.backend.profile.entity.ExperienceLevel;
import com.placementpilot.backend.skill.dto.JobPreferencesRequest;
import com.placementpilot.backend.skill.dto.JobPreferencesResponse;
import com.placementpilot.backend.skill.dto.PreferredLocationDto;
import com.placementpilot.backend.skill.dto.PreferredRoleDto;
import com.placementpilot.backend.skill.dto.UserSkillRequest;
import com.placementpilot.backend.skill.dto.UserSkillResponse;
import com.placementpilot.backend.skill.entity.RemotePreference;
import com.placementpilot.backend.skill.entity.SkillCategory;
import com.placementpilot.backend.skill.entity.SkillProficiencyLevel;
import com.placementpilot.backend.user.dto.AuthResponse;
import com.placementpilot.backend.user.dto.RegisterRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end integration tests for Candidate Profile, Onboarding, Resume upload/download/delete,
 * and strict cross-user ownership isolation.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class ProfileAndOnboardingIntegrationTest {

    @TempDir
    static Path tempResumeDir;

    @DynamicPropertySource
    static void registerResumeDir(DynamicPropertyRegistry registry) {
        registry.add("app.resume.storage.location", () -> tempResumeDir.toAbsolutePath().toString());
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void unauthenticatedRequestsAreRejected() {
        ResponseEntity<String> profileRes = restTemplate.getForEntity("/api/v1/profile", String.class);
        ResponseEntity<String> onboardingRes = restTemplate.getForEntity("/api/v1/onboarding/status", String.class);

        assertThat(profileRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(onboardingRes.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void fullProfileAndOnboardingLifecycleAndCrossUserIsolation() {
        String tokenA = registerAndGetToken("candidate-a-" + UUID.randomUUID() + "@example.com", "Candidate A");
        String tokenB = registerAndGetToken("candidate-b-" + UUID.randomUUID() + "@example.com", "Candidate B");

        // 1. Profile GET & partial PUT
        ResponseEntity<FullProfileResponse> initialProfile = exchange(
                "/api/v1/profile", HttpMethod.GET, null, tokenA, FullProfileResponse.class
        );
        assertThat(initialProfile.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(initialProfile.getBody()).isNotNull();
        assertThat(initialProfile.getBody().profile().profileCompletionPercentage()).isZero();

        ProfileUpdateRequest firstUpdate = new ProfileUpdateRequest(
                "Aarav Sharma", "+919876543210", "NIT Trichy", "B.Tech", "CSE",
                (short) 2026, new BigDecimal("8.80"), AcademicScoreScale.CGPA_10,
                ExperienceLevel.FRESHER, BigDecimal.ZERO,
                "https://github.com/aarav", "https://linkedin.com/in/aarav", null,
                "Bengaluru", "Karnataka", "India"
        );
        ResponseEntity<FullProfileResponse> updated = exchange(
                "/api/v1/profile", HttpMethod.PUT, firstUpdate, tokenA, FullProfileResponse.class
        );
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().profile().profileCompletionPercentage()).isEqualTo((short) 30);

        // Partial update preserves previously set fields
        ProfileUpdateRequest partialUpdate = new ProfileUpdateRequest(
                null, null, null, null, null, null, null, null,
                null, null, null, null, "https://aarav.dev",
                null, null, null
        );
        ResponseEntity<FullProfileResponse> partialRes = exchange(
                "/api/v1/profile", HttpMethod.PUT, partialUpdate, tokenA, FullProfileResponse.class
        );
        assertThat(partialRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(partialRes.getBody().profile().collegeName()).isEqualTo("NIT Trichy");
        assertThat(partialRes.getBody().profile().portfolioUrl()).isEqualTo("https://aarav.dev");

        // Invalid academic score rejected
        ProfileUpdateRequest invalidScore = new ProfileUpdateRequest(
                null, null, null, null, null, null,
                new BigDecimal("12.0"), AcademicScoreScale.CGPA_10,
                null, null, null, null, null, null, null, null
        );
        ResponseEntity<String> invalidScoreRes = exchange(
                "/api/v1/profile", HttpMethod.PUT, invalidScore, tokenA, String.class
        );
        assertThat(invalidScoreRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // 2. Education CRUD + validation + isolation
        EducationRequest eduReq = new EducationRequest(
                "NIT Trichy", "B.Tech", "Computer Science",
                LocalDate.of(2022, 8, 1), LocalDate.of(2026, 5, 15),
                false, new BigDecimal("8.80"), AcademicScoreScale.CGPA_10, "Core CS coursework"
        );
        ResponseEntity<EducationResponse> eduCreated = exchange(
                "/api/v1/profile/education", HttpMethod.POST, eduReq, tokenA, EducationResponse.class
        );
        assertThat(eduCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID eduId = eduCreated.getBody().id();

        // Cross-user update/delete rejected with 404
        ResponseEntity<String> crossEduUpdate = exchange(
                "/api/v1/profile/education/" + eduId, HttpMethod.PUT, eduReq, tokenB, String.class
        );
        assertThat(crossEduUpdate.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Invalid education dates rejected
        EducationRequest badEduDates = new EducationRequest(
                "NIT Trichy", "B.Tech", "CS",
                LocalDate.of(2025, 1, 1), LocalDate.of(2024, 1, 1),
                false, null, null, null
        );
        assertThat(exchange("/api/v1/profile/education", HttpMethod.POST, badEduDates, tokenA, String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        // 3. Work Experience CRUD + isolation
        WorkExperienceRequest expReq = new WorkExperienceRequest(
                "Acme Tech", "SDE Intern", EmploymentType.INTERNSHIP, "Bengaluru", false,
                LocalDate.of(2025, 5, 1), LocalDate.of(2025, 7, 31), false, "Built REST APIs"
        );
        ResponseEntity<WorkExperienceResponse> expCreated = exchange(
                "/api/v1/profile/experience", HttpMethod.POST, expReq, tokenA, WorkExperienceResponse.class
        );
        assertThat(expCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID expId = expCreated.getBody().id();
        assertThat(exchange("/api/v1/profile/experience/" + expId, HttpMethod.DELETE, null, tokenB, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // 4. Projects CRUD + isolation
        ProjectRequest projReq = new ProjectRequest(
                "PlacementPilot", "AI placement assistant", "Java 21, Spring Boot, React",
                "https://github.com/aarav/placementpilot", null,
                LocalDate.of(2025, 1, 1), null, true
        );
        ResponseEntity<ProjectResponse> projCreated = exchange(
                "/api/v1/profile/projects", HttpMethod.POST, projReq, tokenA, ProjectResponse.class
        );
        assertThat(projCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID projId = projCreated.getBody().id();
        assertThat(exchange("/api/v1/profile/projects/" + projId, HttpMethod.DELETE, null, tokenB, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // 5. Skills CRUD + duplicate conflict
        String uniqueSkillName = "Java-" + UUID.randomUUID().toString().substring(0, 6);
        UserSkillRequest skillReq = new UserSkillRequest(
                uniqueSkillName, SkillCategory.TECHNICAL, SkillProficiencyLevel.ADVANCED, new BigDecimal("2.5"), true
        );
        ResponseEntity<UserSkillResponse> skillCreated = exchange(
                "/api/v1/profile/skills", HttpMethod.POST, skillReq, tokenA, UserSkillResponse.class
        );
        assertThat(skillCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID userSkillId = skillCreated.getBody().id();

        ResponseEntity<String> duplicateSkill = exchange(
                "/api/v1/profile/skills", HttpMethod.POST, skillReq, tokenA, String.class
        );
        assertThat(duplicateSkill.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(exchange("/api/v1/profile/skills/" + userSkillId, HttpMethod.DELETE, null, tokenB, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // 6. Job Preferences + salary validation
        JobPreferencesRequest badSalaryPref = new JobPreferencesRequest(
                RemotePreference.HYBRID, new BigDecimal("1500000"), new BigDecimal("1000000"), "INR", (short) 75, (short) 30,
                List.of(new PreferredRoleDto(RoleCategory.JAVA_BACKEND_DEVELOPER, (short) 1)),
                List.of(new PreferredLocationDto("Bengaluru", "Karnataka", "IN", false))
        );
        assertThat(exchange("/api/v1/profile/preferences", HttpMethod.PUT, badSalaryPref, tokenA, String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        JobPreferencesRequest prefReq = new JobPreferencesRequest(
                RemotePreference.HYBRID, new BigDecimal("1000000"), new BigDecimal("1800000"), "INR", (short) 75, (short) 30,
                List.of(new PreferredRoleDto(RoleCategory.JAVA_BACKEND_DEVELOPER, (short) 1)),
                List.of(new PreferredLocationDto("Bengaluru", "Karnataka", "IN", false))
        );
        ResponseEntity<JobPreferencesResponse> prefRes = exchange(
                "/api/v1/profile/preferences", HttpMethod.PUT, prefReq, tokenA, JobPreferencesResponse.class
        );
        assertThat(prefRes.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 7. Onboarding blocked before resume (85%)
        ResponseEntity<OnboardingStatusResponse> statusBeforeResume = exchange(
                "/api/v1/onboarding/status", HttpMethod.GET, null, tokenA, OnboardingStatusResponse.class
        );
        assertThat(statusBeforeResume.getBody().profileCompletionPercentage()).isEqualTo((short) 85);
        assertThat(statusBeforeResume.getBody().missingRequiredFields()).containsExactly("resume");

        ResponseEntity<String> incompleteCompleteAttempt = exchange(
                "/api/v1/onboarding/complete", HttpMethod.PUT, null, tokenA, String.class
        );
        assertThat(incompleteCompleteAttempt.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // 8. Resume upload, invalid file rejection, download, and cross-user isolation
        byte[] pdfContent = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        ResponseEntity<String> rawUploadRes = uploadResume("aarav-resume.pdf", pdfContent, true, tokenA, String.class);
        assertThat(rawUploadRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(rawUploadRes.getBody()).doesNotContain("storageKey");

        // Reject bad extension
        ResponseEntity<String> badFileRes = uploadResume("bad.txt", "plain text".getBytes(StandardCharsets.UTF_8), false, tokenA, String.class);
        assertThat(badFileRes.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResumeResponse[] resumes = exchange("/api/v1/profile/resume", HttpMethod.GET, null, tokenA, ResumeResponse[].class).getBody();
        assertThat(resumes).hasSize(1);
        UUID resumeId = resumes[0].id();

        ResponseEntity<byte[]> downloaded = exchangeBytes("/api/v1/profile/resume/" + resumeId + "/download", tokenA);
        assertThat(downloaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(downloaded.getBody()).isEqualTo(pdfContent);
        assertThat(downloaded.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("aarav-resume.pdf");

        // Cross-user download/delete rejected
        assertThat(exchange("/api/v1/profile/resume/" + resumeId + "/download", HttpMethod.GET, null, tokenB, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(exchange("/api/v1/profile/resume/" + resumeId, HttpMethod.DELETE, null, tokenB, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // 9. Complete onboarding at 100%
        ResponseEntity<OnboardingStatusResponse> completed = exchange(
                "/api/v1/onboarding/complete", HttpMethod.PUT, null, tokenA, OnboardingStatusResponse.class
        );
        assertThat(completed.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(completed.getBody().profileCompletionPercentage()).isEqualTo((short) 100);
        assertThat(completed.getBody().onboardingCompleted()).isTrue();
        assertThat(completed.getBody().onboardingCompletedAt()).isNotNull();

        // 10. Deleting required resume resets onboardingCompleted=false
        ResponseEntity<Void> deletedResume = exchange(
                "/api/v1/profile/resume/" + resumeId, HttpMethod.DELETE, null, tokenA, Void.class
        );
        assertThat(deletedResume.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<OnboardingStatusResponse> statusAfterDelete = exchange(
                "/api/v1/onboarding/status", HttpMethod.GET, null, tokenA, OnboardingStatusResponse.class
        );
        assertThat(statusAfterDelete.getBody().profileCompletionPercentage()).isEqualTo((short) 85);
        assertThat(statusAfterDelete.getBody().onboardingCompleted()).isFalse();
    }

    private String registerAndGetToken(String email, String fullName) {
        RegisterRequest req = new RegisterRequest(email, "StrongPass@123", fullName, "User");
        ResponseEntity<AuthResponse> res = restTemplate.postForEntity("/api/v1/auth/register", req, AuthResponse.class);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(res.getBody()).isNotNull();
        return res.getBody().accessToken();
    }

    private <T> ResponseEntity<T> exchange(String url, HttpMethod method, Object body, String token, Class<T> responseType) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        return restTemplate.exchange(url, method, new HttpEntity<>(body, headers), responseType);
    }

    private ResponseEntity<byte[]> exchangeBytes(String url, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), byte[].class);
    }

    private <T> ResponseEntity<T> uploadResume(String filename, byte[] bytes, boolean primary, String token, Class<T> responseType) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", resource);
        return restTemplate.exchange(
                "/api/v1/profile/resume?primary=" + primary,
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                responseType
        );
    }
}
