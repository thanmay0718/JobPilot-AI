package com.placementpilot.backend.profile.storage;

import com.placementpilot.backend.profile.entity.ResumeStorageProvider;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

/**
 * Storage abstraction decoupling resume domain logic from LOCAL filesystem and S3-compatible providers.
 */
public interface ResumeStorageService {

    ResumeStorageProvider provider();

    StoredResumeObject store(UUID userId, String originalFilename, InputStream content) throws IOException;

    InputStream load(String storageKey) throws IOException;

    void delete(String storageKey) throws IOException;
}
