package com.placementpilot.backend.profile.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.common.model.AcademicScoreScale;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.profile.dto.FullProfileResponse;
import com.placementpilot.backend.profile.dto.ProfileSummaryResponse;
import com.placementpilot.backend.profile.dto.ProfileUpdateRequest;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.skill.service.JobPreferenceService;
import com.placementpilot.backend.skill.service.UserSkillService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Manages the authenticated candidate's aggregated profile and personal/academic details.
 */
@Service
public class ProfileService {

    private final UserProfileRepository userProfileRepository;
    private final EducationService educationService;
    private final WorkExperienceService workExperienceService;
    private final ProjectService projectService;
    private final UserSkillService userSkillService;
    private final ResumeService resumeService;
    private final JobPreferenceService jobPreferenceService;
    private final ProfileCompletionService profileCompletionService;
    private JobMatchRepository jobMatchRepository;

    @Autowired(required = false)
    public void setJobMatchRepository(JobMatchRepository jobMatchRepository) {
        this.jobMatchRepository = jobMatchRepository;
    }

    public ProfileService(
            UserProfileRepository userProfileRepository,
            EducationService educationService,
            WorkExperienceService workExperienceService,
            ProjectService projectService,
            UserSkillService userSkillService,
            ResumeService resumeService,
            JobPreferenceService jobPreferenceService,
            ProfileCompletionService profileCompletionService
    ) {
        this.userProfileRepository = userProfileRepository;
        this.educationService = educationService;
        this.workExperienceService = workExperienceService;
        this.projectService = projectService;
        this.userSkillService = userSkillService;
        this.resumeService = resumeService;
        this.jobPreferenceService = jobPreferenceService;
        this.profileCompletionService = profileCompletionService;
    }

    @Transactional(readOnly = true)
    public FullProfileResponse getFullProfile(UUID userId) {
        UserProfile profile = userProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));
        return buildFullProfile(userId, profile);
    }

    @Transactional
    public FullProfileResponse updateProfile(UUID userId, ProfileUpdateRequest request) {
        UserProfile profile = userProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));

        if (request.fullName() != null) profile.setFullName(request.fullName());
        if (request.phoneNumber() != null) profile.setPhoneNumber(request.phoneNumber());
        if (request.collegeName() != null) profile.setCollegeName(request.collegeName());
        if (request.degree() != null) profile.setDegree(request.degree());
        if (request.branch() != null) profile.setBranch(request.branch());
        if (request.graduationYear() != null) profile.setGraduationYear(request.graduationYear());
        if (request.academicScore() != null) profile.setAcademicScore(request.academicScore());
        if (request.academicScoreType() != null) profile.setAcademicScoreType(request.academicScoreType());
        if (request.experienceLevel() != null) profile.setExperienceLevel(request.experienceLevel());
        if (request.totalExperienceYears() != null) profile.setTotalExperienceYears(request.totalExperienceYears());
        if (request.githubUrl() != null) profile.setGithubUrl(request.githubUrl());
        if (request.linkedinUrl() != null) profile.setLinkedinUrl(request.linkedinUrl());
        if (request.portfolioUrl() != null) profile.setPortfolioUrl(request.portfolioUrl());
        if (request.currentCity() != null) profile.setCurrentCity(request.currentCity());
        if (request.currentState() != null) profile.setCurrentState(request.currentState());
        if (request.currentCountry() != null) profile.setCurrentCountry(request.currentCountry());

        validateAcademicScore(profile.getAcademicScore(), profile.getAcademicScoreType());

        userProfileRepository.save(profile);
        if (jobMatchRepository != null && (request.graduationYear() != null
                || request.experienceLevel() != null
                || request.totalExperienceYears() != null)) {
            jobMatchRepository.markLatestStaleByUserId(userId);
        }
        profileCompletionService.recalculate(userId);
        UserProfile updated = userProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Profile not found."));
        return buildFullProfile(userId, updated);
    }

    public static void validateAcademicScore(BigDecimal score, AcademicScoreScale scale) {
        if (score == null) {
            return;
        }
        if (scale == null) {
            throw new BusinessValidationException("Academic score scale is required when academic score is provided.");
        }
        BigDecimal max = switch (scale) {
            case CGPA_10 -> BigDecimal.valueOf(10);
            case CGPA_4 -> BigDecimal.valueOf(4);
            case PERCENTAGE -> BigDecimal.valueOf(100);
        };
        if (score.compareTo(BigDecimal.ZERO) < 0 || score.compareTo(max) > 0) {
            throw new BusinessValidationException("Academic score must be between 0 and " + max + " for " + scale + ".");
        }
    }

    private FullProfileResponse buildFullProfile(UUID userId, UserProfile profile) {
        ProfileSummaryResponse summary = new ProfileSummaryResponse(
                userId,
                profile.getUser().getEmail(),
                profile.getFullName(),
                profile.getPhoneNumber(),
                profile.getCollegeName(),
                profile.getDegree(),
                profile.getBranch(),
                profile.getGraduationYear(),
                profile.getAcademicScore(),
                profile.getAcademicScoreType(),
                profile.getExperienceLevel(),
                profile.getTotalExperienceYears(),
                profile.getGithubUrl(),
                profile.getLinkedinUrl(),
                profile.getPortfolioUrl(),
                profile.getCurrentCity(),
                profile.getCurrentState(),
                profile.getCurrentCountry(),
                profile.getProfileCompletionPct(),
                profile.isProfileComplete(),
                profile.isOnboardingCompleted(),
                profile.getOnboardingCompletedAt()
        );
        return new FullProfileResponse(
                summary,
                educationService.list(userId),
                workExperienceService.list(userId),
                projectService.list(userId),
                userSkillService.list(userId),
                resumeService.list(userId),
                jobPreferenceService.getPreferences(userId)
        );
    }
}
