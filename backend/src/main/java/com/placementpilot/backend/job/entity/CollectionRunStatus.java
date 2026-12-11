package com.placementpilot.backend.job.entity;

/**
 * Lifecycle state of a job collection run.
 */
public enum CollectionRunStatus {
    RUNNING,
    COMPLETED,
    PARTIAL,
    FAILED
}
