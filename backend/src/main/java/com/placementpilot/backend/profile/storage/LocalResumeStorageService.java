package com.placementpilot.backend.profile.storage;

import com.placementpilot.backend.profile.entity.ResumeStorageProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Development local-filesystem implementation of {@link ResumeStorageService}.
 */
@Service
@ConditionalOnProperty(name = "app.storage.resume.provider", havingValue = "LOCAL", matchIfMissing = true)
public class LocalResumeStorageService implements ResumeStorageService {

    private final Path rootDirectory;

    public LocalResumeStorageService(
            @Value("${app.resume.storage.location:${app.storage.resume.local-dir:${java.io.tmpdir}/placementpilot-resumes}}") String localDir
    ) {
        this.rootDirectory = Paths.get(localDir).toAbsolutePath().normalize();
    }

    @Override
    public ResumeStorageProvider provider() {
        return ResumeStorageProvider.LOCAL;
    }

    @Override
    public StoredResumeObject store(UUID userId, String originalFilename, InputStream content) throws IOException {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(originalFilename, "originalFilename must not be null");
        Objects.requireNonNull(content, "content must not be null");

        String safeName = Paths.get(originalFilename).getFileName().toString().replaceAll("[^a-zA-Z0-9._-]", "_");
        String storageKey = userId + "/" + UUID.randomUUID() + "-" + safeName;
        Path target = resolveSafePath(storageKey);
        Files.createDirectories(target.getParent());

        MessageDigest digest = sha256Digest();
        long bytesWritten;
        try (DigestInputStream digestIn = new DigestInputStream(content, digest)) {
            bytesWritten = Files.copy(digestIn, target);
        }

        String checksum = HexFormat.of().formatHex(digest.digest());
        return new StoredResumeObject(ResumeStorageProvider.LOCAL, storageKey, checksum, bytesWritten);
    }

    @Override
    public InputStream load(String storageKey) throws IOException {
        Path target = resolveSafePath(storageKey);
        return Files.newInputStream(target);
    }

    @Override
    public void delete(String storageKey) throws IOException {
        Path target = resolveSafePath(storageKey);
        Files.deleteIfExists(target);
    }

    private Path resolveSafePath(String storageKey) {
        Objects.requireNonNull(storageKey, "storageKey must not be null");
        Path resolved = rootDirectory.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootDirectory)) {
            throw new IllegalArgumentException("Invalid resume storage key path");
        }
        return resolved;
    }

    private static MessageDigest sha256Digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}
