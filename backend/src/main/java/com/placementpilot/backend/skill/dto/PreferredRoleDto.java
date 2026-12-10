package com.placementpilot.backend.skill.dto;

import com.placementpilot.backend.common.model.RoleCategory;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record PreferredRoleDto(
        @NotNull(message = "Role category is required")
        RoleCategory roleCategory,

        @Min(value = 1, message = "Priority rank must be >= 1")
        Short priorityRank
) {
    public PreferredRoleDto {
        if (priorityRank == null) {
            priorityRank = 1;
        }
    }
}
