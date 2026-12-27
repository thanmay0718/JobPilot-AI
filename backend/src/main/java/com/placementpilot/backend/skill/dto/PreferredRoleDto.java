package com.placementpilot.backend.skill.dto;

import com.placementpilot.backend.common.model.RoleCategory;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record PreferredRoleDto(
        RoleCategory roleCategory,

        @Size(max = 120, message = "Custom role label must not exceed 120 characters")
        String customRoleLabel,

        @Min(value = 1, message = "Priority rank must be >= 1")
        Short priorityRank
) {
    public PreferredRoleDto(RoleCategory roleCategory, Short priorityRank) {
        this(roleCategory, null, priorityRank);
    }

    public PreferredRoleDto {
        customRoleLabel = customRoleLabel == null || customRoleLabel.isBlank() ? null : customRoleLabel.trim();
        if (priorityRank == null) {
            priorityRank = 1;
        }
    }
}
