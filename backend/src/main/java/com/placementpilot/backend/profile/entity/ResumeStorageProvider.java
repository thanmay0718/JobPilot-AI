package com.placementpilot.backend.profile.entity;

/**
 * Supported hybrid storage backends for resume binaries (never stored in PostgreSQL).
 */
public enum ResumeStorageProvider {
    LOCAL,
    S3
}
