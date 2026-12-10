package com.placementpilot.backend.profile.storage;

import com.placementpilot.backend.profile.entity.ResumeStorageProvider;

/**
 * Metadata returned after persisting a resume binary in external storage.
 */
public record StoredResumeObject(
        ResumeStorageProvider storageProvider,
        String storageKey,
        String checksumSha256,
        long fileSizeBytes
) {
}
