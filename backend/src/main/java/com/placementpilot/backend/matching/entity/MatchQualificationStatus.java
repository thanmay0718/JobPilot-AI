package com.placementpilot.backend.matching.entity;

/**
 * Separate, explainable match quality and future-alert eligibility outcome.
 * Raw match score alone never determines qualification.
 */
public enum MatchQualificationStatus {
    QUALIFIED,
    BELOW_THRESHOLD,
    LOW_CONFIDENCE,
    INSUFFICIENT_DATA,
    LOCATION_MISMATCH,
    WORK_MODE_MISMATCH,
    EXPERIENCE_MISMATCH,
    STALE_MATCH,
    INACTIVE_JOB
}
