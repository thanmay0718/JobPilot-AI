package com.placementpilot.backend.company.entity;

/**
 * Verification state of a company's careers URL or source endpoint.
 */
public enum CareersVerificationStatus {
    VERIFIED,
    REDIRECTED,
    UNAVAILABLE,
    BLOCKED,
    REQUIRES_MANUAL_REVIEW,
    NOT_CHECKED
}
