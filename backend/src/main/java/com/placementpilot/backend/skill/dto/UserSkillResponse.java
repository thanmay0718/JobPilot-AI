package com.placementpilot.backend.skill.dto;

import com.placementpilot.backend.skill.entity.SkillCategory;
import com.placementpilot.backend.skill.entity.SkillProficiencyLevel;

import java.math.BigDecimal;
import java.util.UUID;

public record UserSkillResponse(
        UUID id,
        UUID skillId,
        String skillName,
        String normalizedName,
        SkillCategory category,
        SkillProficiencyLevel proficiencyLevel,
        BigDecimal yearsOfExperience,
        boolean primary
) {
}
