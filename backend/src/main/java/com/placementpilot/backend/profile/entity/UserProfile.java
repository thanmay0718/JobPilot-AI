package com.placementpilot.backend.profile.entity;

import com.placementpilot.backend.common.entity.BaseAuditEntity;
import com.placementpilot.backend.common.model.AcademicScoreScale;
import com.placementpilot.backend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Candidate profile summary and eligibility metadata (1:1 with User).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "user_profiles")
public class UserProfile extends BaseAuditEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "phone_number", length = 20)
    private String phoneNumber;

    @Column(name = "college_name", length = 255)
    private String collegeName;

    @Column(name = "degree", length = 100)
    private String degree;

    @Column(name = "branch", length = 120)
    private String branch;

    @Column(name = "graduation_year")
    private Short graduationYear;

    @Column(name = "academic_score", precision = 5, scale = 2)
    private BigDecimal academicScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "academic_score_type", length = 20)
    private AcademicScoreScale academicScoreType;

    @Enumerated(EnumType.STRING)
    @Column(name = "experience_level", nullable = false, length = 30)
    private ExperienceLevel experienceLevel = ExperienceLevel.FRESHER;

    @Column(name = "total_experience_years", nullable = false, precision = 4, scale = 1)
    private BigDecimal totalExperienceYears = BigDecimal.ZERO;

    @Column(name = "github_url", length = 500)
    private String githubUrl;

    @Column(name = "linkedin_url", length = 500)
    private String linkedinUrl;

    @Column(name = "portfolio_url", length = 500)
    private String portfolioUrl;

    @Column(name = "current_city", length = 100)
    private String currentCity;

    @Column(name = "current_state", length = 100)
    private String currentState;

    @Column(name = "current_country", length = 100)
    private String currentCountry;

    @Column(name = "profile_completion_pct", nullable = false)
    private Short profileCompletionPct = 0;

    @Column(name = "is_profile_complete", nullable = false)
    private boolean profileComplete = false;

    @Column(name = "onboarding_completed", nullable = false)
    private boolean onboardingCompleted = false;

    @Column(name = "onboarding_completed_at")
    private Instant onboardingCompletedAt;
}
