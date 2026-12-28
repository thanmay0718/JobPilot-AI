package com.placementpilot.backend.profile.dto;

import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.entity.ResumeStorageProvider;

import java.time.Instant;
import java.util.UUID;

/**
 * Safe resume metadata DTO (never exposes internal storage keys or filesystem paths).
 */
public record ResumeResponse(
        UUID id,
        UUID collectionId,
        String displayName,
        Integer versionNumber,
        String changeNotes,
        String fileName,
        String contentType,
        Long fileSizeBytes,
        ResumeStorageProvider storageProvider,
        String checksumSha256,
        Instant uploadedAt,
        boolean primary,
        ResumeParseStatus parseStatus,
        Instant parsedAt
) {
}
