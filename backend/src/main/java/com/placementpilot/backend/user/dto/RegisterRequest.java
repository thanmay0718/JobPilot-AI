package com.placementpilot.backend.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Candidate registration request payload. Role and account status are never client-controlled.
 */
public record RegisterRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        @Size(max = 255, message = "Email must not exceed 255 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password,

        @NotBlank(message = "First name is required")
        @Size(max = 75, message = "First name must not exceed 75 characters")
        String firstName,

        @NotBlank(message = "Last name is required")
        @Size(max = 75, message = "Last name must not exceed 75 characters")
        String lastName
) {
    public RegisterRequest {
        email = email == null ? null : email.trim();
        firstName = firstName == null ? null : firstName.trim();
        lastName = lastName == null ? null : lastName.trim();
    }
}
