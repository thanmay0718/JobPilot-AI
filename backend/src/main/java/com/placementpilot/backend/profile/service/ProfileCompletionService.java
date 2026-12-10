package com.placementpilot.backend.profile.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.profile.dto.OnboardingStatusResponse;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.EducationRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.skill.repository.PreferredLocationRepository;
import com.placementpilot.backend.skill.repository.PreferredRoleRepository;
import com.placementpilot.backend.skill.repository.UserSkillRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Deterministic backend calculator for candidate profile completion percentage and onboarding eligibility.
 */
@Service
public class ProfileCompletionService {

    private static final String SECTION_PERSONAL_INFO = "PERSONAL_INFO";
    private static final String SECTION_EDUCATION = "EDUCATION";
    private static final String SECTION_SKILLS = "SKILLS";
    private static final String SECTION_JOB_PREFERENCES = "JOB_PREFERENCES";
    private static final String SECTION_RESUME = "RESUME";

    private final UserProfileRepository userProfileRepository;
    private final EducationRepository educationRepository;
    private final UserSkillRepository userSkillRepository;
    private final PreferredRoleRepository preferredRoleRepository;
    private final PreferredLocationRepository preferredLocationRepository;
    private final ResumeRepository resumeRepository;

    public ProfileCompletionService(
            UserProfileRepository userProfileRepository,
            EducationRepository educationRepository,
            UserSkillRepository userSkillRepository,
            PreferredRoleRepository preferredRoleRepository,
            PreferredLocationRepository preferredLocationRepository,
            ResumeRepository resumeRepository
    ) {
        this.userProfileRepository = userProfileRepository;
        this.educationRepository = educationRepository;
        this.userSkillRepository = userSkillRepository;
        this.preferredRoleRepository = preferredRoleRepository;
        this.preferredLocationRepository = preferredLocationRepository;
        this.resumeRepository = resumeRepository;
    }

    @Transactional
    public OnboardingStatusResponse recalculate(UUID userId) {
        UserProfile profile = userProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));

        Evaluation eval = evaluate(userId, profile);
        profile.setProfileCompletionPct(eval.percentage());
        profile.setProfileComplete(eval.missingRequiredFields().isEmpty());

        if (!profile.isProfileComplete() && profile.isOnboardingCompleted()) {
            profile.setOnboardingCompleted(false);
            profile.setOnboardingCompletedAt(null);
        }

        profile = userProfileRepository.save(profile);
        return toStatusResponse(profile, eval);
    }

    @Transactional(readOnly = true)
    public OnboardingStatusResponse getStatus(UUID userId) {
        UserProfile profile = userProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));
        Evaluation eval = evaluate(userId, profile);
        return toStatusResponse(profile, eval);
    }

    @Transactional
    public OnboardingStatusResponse completeOnboarding(UUID userId) {
        UserProfile profile = userProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));
        Evaluation eval = evaluate(userId, profile);

        profile.setProfileCompletionPct(eval.percentage());
        profile.setProfileComplete(eval.missingRequiredFields().isEmpty());

        if (!eval.missingRequiredFields().isEmpty()) {
            userProfileRepository.save(profile);
            throw new BusinessValidationException(
                    "Onboarding cannot be completed. Missing required items: "
                            + String.join(", ", eval.missingRequiredFields())
            );
        }

        if (!profile.isOnboardingCompleted()) {
            profile.setOnboardingCompleted(true);
            profile.setOnboardingCompletedAt(Instant.now());
        }
        profile = userProfileRepository.save(profile);
        return toStatusResponse(profile, eval);
    }

    private Evaluation evaluate(UUID userId, UserProfile profile) {
        int score = 0;
        List<String> completedSections = new ArrayList<>();
        List<String> pendingSections = new ArrayList<>();
        List<String> missingRequired = new ArrayList<>();

        // 1. Personal & Academic Info (30%)
        boolean hasFullName = isNotBlank(profile.getFullName());
        boolean hasPhone = isNotBlank(profile.getPhoneNumber());
        boolean hasCollege = isNotBlank(profile.getCollegeName());
        boolean hasDegree = isNotBlank(profile.getDegree());
        boolean hasDegreeAndBranch = hasDegree && isNotBlank(profile.getBranch());
        boolean hasGradYear = profile.getGraduationYear() != null;
        boolean hasAcademicScore = profile.getAcademicScore() != null && profile.getAcademicScoreType() != null;

        if (hasFullName) score += 5; else missingRequired.add("fullName");
        if (hasPhone) score += 5; else missingRequired.add("phoneNumber");
        if (hasCollege) score += 5; else missingRequired.add("collegeName");
        if (hasDegreeAndBranch) score += 5;
        if (!hasDegree) missingRequired.add("degree");
        if (hasGradYear) score += 5; else missingRequired.add("graduationYear");
        if (hasAcademicScore) score += 5;

        if (hasFullName && hasPhone && hasCollege && hasDegree && hasGradYear) {
            completedSections.add(SECTION_PERSONAL_INFO);
        } else {
            pendingSections.add(SECTION_PERSONAL_INFO);
        }

        // 2. Education History (15%)
        boolean hasEducation = !educationRepository.findByUserIdOrderByEndDateDesc(userId).isEmpty();
        if (hasEducation) {
            score += 15;
            completedSections.add(SECTION_EDUCATION);
        } else {
            pendingSections.add(SECTION_EDUCATION);
            missingRequired.add("education");
        }

        // 3. Skills (20%)
        boolean hasSkills = !userSkillRepository.findByUserId(userId).isEmpty();
        if (hasSkills) {
            score += 20;
            completedSections.add(SECTION_SKILLS);
        } else {
            pendingSections.add(SECTION_SKILLS);
            missingRequired.add("skills");
        }

        // 4. Job Preferences (20%)
        boolean hasRoles = !preferredRoleRepository.findByUserIdOrderByPriorityRankAsc(userId).isEmpty();
        boolean hasLocations = !preferredLocationRepository.findByUserId(userId).isEmpty();
        if (hasRoles) score += 10; else missingRequired.add("preferredRoles");
        if (hasLocations) score += 10; else missingRequired.add("preferredLocations");

        if (hasRoles && hasLocations) {
            completedSections.add(SECTION_JOB_PREFERENCES);
        } else {
            pendingSections.add(SECTION_JOB_PREFERENCES);
        }

        // 5. Resume (15%)
        boolean hasResume = !resumeRepository.findByUserIdOrderByUploadedAtDesc(userId).isEmpty();
        if (hasResume) {
            score += 15;
            completedSections.add(SECTION_RESUME);
        } else {
            pendingSections.add(SECTION_RESUME);
            missingRequired.add("resume");
        }

        return new Evaluation((short) score, completedSections, pendingSections, missingRequired);
    }

    private static OnboardingStatusResponse toStatusResponse(UserProfile profile, Evaluation eval) {
        return new OnboardingStatusResponse(
                profile.isOnboardingCompleted(),
                profile.getOnboardingCompletedAt(),
                eval.percentage(),
                eval.completedSections(),
                eval.pendingSections(),
                eval.missingRequiredFields()
        );
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }

    private record Evaluation(
            short percentage,
            List<String> completedSections,
            List<String> pendingSections,
            List<String> missingRequiredFields
    ) {
    }
}
