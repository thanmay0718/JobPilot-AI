package com.placementpilot.backend.common.model;

/**
 * Lifecycle states for human-in-the-loop job applications.
 */
public enum ApplicationStatus {
    PENDING_APPROVAL,
    APPROVED,
    SKIPPED,
    SUBMITTED,
    INTERVIEW,
    OFFER,
    REJECTED,
    WITHDRAWN
}
