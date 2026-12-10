package com.placementpilot.backend.profile.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.model.AcademicScoreScale;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.profile.dto.OnboardingStatusResponse;
import com.placementpilot.backend.profile.entity.Education;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.EducationRepository;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.skill.entity.PreferredLocation;
import com.placementpilot.backend.skill.entity.PreferredRole;
import com.placementpilot.backend.skill.entity.UserSkill;
import com.placementpilot.backend.skill.repository.PreferredLocationRepository;
import com.placementpilot.backend.skill.repository.PreferredRoleRepository;
import com.placementpilot.backend.skill.repository.UserSkillRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProfileCompletionServiceTest {

    @Mock
    private UserProfileRepository userProfileRepository;
    @Mock
    private EducationRepository educationRepository;
    @Mock
    private UserSkillRepository userSkillRepository;
    @Mock
    private PreferredRoleRepository preferredRoleRepository;
    @Mock
    private PreferredLocationRepository preferredLocationRepository;
    @Mock
    private ResumeRepository resumeRepository;

    private ProfileCompletionService service;
    private UUID userId;
    private UserProfile profile;

    @BeforeEach
    void setUp() {
        service = new ProfileCompletionService(
                userProfileRepository,
                educationRepository,
                userSkillRepository,
                preferredRoleRepository,
                preferredLocationRepository,
                resumeRepository
        );
        userId = UUID.randomUUID();
        profile = new UserProfile();
        when(userProfileRepository.findByUserId(userId)).thenReturn(Optional.of(profile));
    }

    @Test
    void recalculateComputesZeroWhenAllSectionsEmpty() {
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        when(educationRepository.findByUserIdOrderByEndDateDesc(userId)).thenReturn(List.of());
        when(userSkillRepository.findByUserId(userId)).thenReturn(List.of());
        when(preferredRoleRepository.findByUserIdOrderByPriorityRankAsc(userId)).thenReturn(List.of());
        when(preferredLocationRepository.findByUserId(userId)).thenReturn(List.of());
        when(resumeRepository.findByUserIdOrderByUploadedAtDesc(userId)).thenReturn(List.of());

        OnboardingStatusResponse status = service.recalculate(userId);

        assertThat(status.profileCompletionPercentage()).isZero();
        assertThat(status.onboardingCompleted()).isFalse();
        assertThat(status.missingRequiredFields()).containsExactlyInAnyOrder(
                "fullName", "phoneNumber", "collegeName", "degree", "graduationYear",
                "education", "skills", "preferredRoles", "preferredLocations", "resume"
        );
    }

    @Test
    void completeOnboardingSucceedsAtFullCompletionWithoutWorkExperienceOrProjects() {
        populateCompleteProfile();
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        when(educationRepository.findByUserIdOrderByEndDateDesc(userId)).thenReturn(List.of(new Education()));
        when(userSkillRepository.findByUserId(userId)).thenReturn(List.of(new UserSkill()));
        PreferredRole role = new PreferredRole();
        role.setRoleCategory(RoleCategory.SDE_SOFTWARE_ENGINEER);
        when(preferredRoleRepository.findByUserIdOrderByPriorityRankAsc(userId)).thenReturn(List.of(role));
        when(preferredLocationRepository.findByUserId(userId)).thenReturn(List.of(new PreferredLocation()));
        when(resumeRepository.findByUserIdOrderByUploadedAtDesc(userId)).thenReturn(List.of(new Resume()));

        OnboardingStatusResponse status = service.completeOnboarding(userId);

        assertThat(status.profileCompletionPercentage()).isEqualTo((short) 100);
        assertThat(status.onboardingCompleted()).isTrue();
        assertThat(status.onboardingCompletedAt()).isNotNull();
        assertThat(status.missingRequiredFields()).isEmpty();
    }

    @Test
    void completeOnboardingThrowsWhenResumeMissing() {
        populateCompleteProfile();
        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        when(educationRepository.findByUserIdOrderByEndDateDesc(userId)).thenReturn(List.of(new Education()));
        when(userSkillRepository.findByUserId(userId)).thenReturn(List.of(new UserSkill()));
        when(preferredRoleRepository.findByUserIdOrderByPriorityRankAsc(userId)).thenReturn(List.of(new PreferredRole()));
        when(preferredLocationRepository.findByUserId(userId)).thenReturn(List.of(new PreferredLocation()));
        when(resumeRepository.findByUserIdOrderByUploadedAtDesc(userId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.completeOnboarding(userId))
                .isInstanceOf(BusinessValidationException.class)
                .hasMessageContaining("resume");
    }

    @Test
    void recalculateResetsOnboardingCompletedWhenRequiredItemDeleted() {
        populateCompleteProfile();
        profile.setOnboardingCompleted(true);
        profile.setOnboardingCompletedAt(Instant.now());

        when(userProfileRepository.save(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        when(educationRepository.findByUserIdOrderByEndDateDesc(userId)).thenReturn(List.of());
        when(userSkillRepository.findByUserId(userId)).thenReturn(List.of(new UserSkill()));
        when(preferredRoleRepository.findByUserIdOrderByPriorityRankAsc(userId)).thenReturn(List.of(new PreferredRole()));
        when(preferredLocationRepository.findByUserId(userId)).thenReturn(List.of(new PreferredLocation()));
        when(resumeRepository.findByUserIdOrderByUploadedAtDesc(userId)).thenReturn(List.of(new Resume()));

        OnboardingStatusResponse status = service.recalculate(userId);

        assertThat(status.profileCompletionPercentage()).isEqualTo((short) 85);
        assertThat(status.onboardingCompleted()).isFalse();
        assertThat(status.onboardingCompletedAt()).isNull();
    }

    private void populateCompleteProfile() {
        profile.setFullName("Aarav Sharma");
        profile.setPhoneNumber("+919876543210");
        profile.setCollegeName("NIT Trichy");
        profile.setDegree("B.Tech");
        profile.setBranch("CSE");
        profile.setGraduationYear((short) 2026);
        profile.setAcademicScore(new BigDecimal("8.75"));
        profile.setAcademicScoreType(AcademicScoreScale.CGPA_10);
    }
}
