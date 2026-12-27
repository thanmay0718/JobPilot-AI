package com.placementpilot.backend.common.model;

/**
 * Lifecycle states for human-in-the-loop job applications.
 */
public enum ApplicationStatus {
    PENDING_APPROVAL,
    APPROVED,
    SKIPPED,
    SUBMITTED,
    UNDER_REVIEW,
    SHORTLISTED,
    ASSESSMENT,
    INTERVIEW,
    OFFER,
    OFFER_ACCEPTED,
    OFFER_DECLINED,
    REJECTED,
    WITHDRAWN
}
