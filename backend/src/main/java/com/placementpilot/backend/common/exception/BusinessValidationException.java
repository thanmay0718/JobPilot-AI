package com.placementpilot.backend.common.exception;

/**
 * Thrown when domain-level validation fails (e.g., invalid date range, salary range, or incomplete onboarding).
 */
public class BusinessValidationException extends RuntimeException {

    public BusinessValidationException(String message) {
        super(message);
    }
}
