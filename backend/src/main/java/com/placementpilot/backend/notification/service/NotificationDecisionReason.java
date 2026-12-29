package com.placementpilot.backend.notification.service;

/**
 * Explicit decision reason returned by {@link NotificationEligibilityService}.
 */
public enum NotificationDecisionReason {
    ELIGIBLE,
    ALREADY_NOTIFIED,
    USER_INACTIVE,
    JOB_INACTIVE,
    JOB_EXPIRED,
    MATCH_STALE,
    MATCH_NOT_LATEST,
    MATCH_NOT_QUALIFIED,
    BELOW_USER_THRESHOLD,
    CHANNEL_DISABLED,
    QUIET_HOURS,
    INSUFFICIENT_DATA,
    USER_PREFERENCES_NOT_SATISFIED,
    COMPANY_UNVERIFIED,
    RESUME_NOT_PARSED,
    ROLE_OR_ELIGIBILITY_MISMATCH,
    ALREADY_APPLIED,
    INVALID_JOB_URL
}
