package com.placementpilot.backend.skill.dto;

import com.placementpilot.backend.skill.entity.SkillCategory;
import com.placementpilot.backend.skill.entity.SkillProficiencyLevel;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record UserSkillRequest(
        @NotBlank(message = "Skill name is required")
        @Size(max = 100, message = "Skill name must not exceed 100 characters")
        String skillName,

        @NotNull(message = "Skill category is required")
        SkillCategory category,

        @NotNull(message = "Proficiency level is required")
        SkillProficiencyLevel proficiencyLevel,

        @DecimalMin(value = "0.0", message = "Years of experience must be >= 0")
        @DecimalMax(value = "60.0", message = "Years of experience must be <= 60")
        BigDecimal yearsOfExperience,

        boolean primary
) {
    public UserSkillRequest {
        skillName = skillName == null ? null : skillName.trim();
    }
}
