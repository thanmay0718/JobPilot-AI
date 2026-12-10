package com.placementpilot.backend.skill.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PreferredLocationDto(
        @NotBlank(message = "City is required")
        @Size(max = 100, message = "City must not exceed 100 characters")
        String city,

        @Size(max = 100, message = "State must not exceed 100 characters")
        String state,

        @Size(min = 2, max = 2, message = "Country code must be 2 characters")
        String countryCode,

        boolean remoteRegion
) {
    public PreferredLocationDto {
        city = city == null ? null : city.trim();
        state = state == null ? null : state.trim();
        countryCode = (countryCode == null || countryCode.isBlank()) ? "IN" : countryCode.trim().toUpperCase();
    }
}
