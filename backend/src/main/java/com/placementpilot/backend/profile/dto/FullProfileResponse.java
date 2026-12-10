package com.placementpilot.backend.profile.dto;

import com.placementpilot.backend.skill.dto.JobPreferencesResponse;
import com.placementpilot.backend.skill.dto.UserSkillResponse;

import java.util.List;

/**
 * Aggregated candidate profile response for GET /api/v1/profile.
 */
public record FullProfileResponse(
        ProfileSummaryResponse profile,
        List<EducationResponse> educations,
        List<WorkExperienceResponse> workExperiences,
        List<ProjectResponse> projects,
        List<UserSkillResponse> skills,
        List<ResumeResponse> resumes,
        JobPreferencesResponse preferences
) {
}
