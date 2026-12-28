package com.placementpilot.backend.profile.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.profile.dto.ResumeResponse;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.entity.ResumeParseStatus;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import com.placementpilot.backend.profile.storage.ResumeStorageService;
import com.placementpilot.backend.profile.storage.StoredResumeObject;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Manages resume upload validation, storage abstraction orchestration, metadata persistence,
 * secure download, and reliable deletion/cleanup.
 */
@Service
public class ResumeService {

    private static final Logger log = LoggerFactory.getLogger(ResumeService.class);

    private final ResumeRepository resumeRepository;
    private final UserRepository userRepository;
    private final ResumeStorageService resumeStorageService;
    private final ProfileCompletionService profileCompletionService;
    private final ResumeDocumentValidator documentValidator;
    private final JobMatchRepository jobMatchRepository;
    private final long maxFileSizeBytes;

    @org.springframework.beans.factory.annotation.Autowired
    public ResumeService(
            ResumeRepository resumeRepository,
            UserRepository userRepository,
            ResumeStorageService resumeStorageService,
            ProfileCompletionService profileCompletionService,
            ResumeDocumentValidator documentValidator,
            JobMatchRepository jobMatchRepository,
            @Value("${app.resume.max-file-size-bytes:5242880}") long maxFileSizeBytes
    ) {
        this.resumeRepository = resumeRepository;
        this.userRepository = userRepository;
        this.resumeStorageService = resumeStorageService;
        this.profileCompletionService = profileCompletionService;
        this.documentValidator = documentValidator;
        this.jobMatchRepository = jobMatchRepository;
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public ResumeService(
            ResumeRepository resumeRepository,
            UserRepository userRepository,
            ResumeStorageService resumeStorageService,
            ProfileCompletionService profileCompletionService,
            ResumeDocumentValidator documentValidator,
            long maxFileSizeBytes
    ) {
        this(resumeRepository, userRepository, resumeStorageService, profileCompletionService, documentValidator, null, maxFileSizeBytes);
    }

    public record ResumeDownload(ResumeResponse metadata, byte[] bytes) {
    }

    @Transactional(readOnly = true)
    public List<ResumeResponse> list(UUID userId) {
        return resumeRepository.findByUserIdOrderByUploadedAtDesc(userId).stream()
                .map(ResumeService::toResponse)
                .toList();
    }

    @Transactional
    public ResumeResponse upload(UUID userId, MultipartFile file, boolean primary) {
        if (file == null || file.isEmpty()) {
            throw new BusinessValidationException("Resume file must not be empty.");
        }
        if (file.getSize() > maxFileSizeBytes) {
            throw new BusinessValidationException("Resume file exceeds maximum allowed size of " + maxFileSizeBytes + " bytes.");
        }

        String originalName = sanitizeFilename(file.getOriginalFilename());
        String extension = extractExtension(originalName);
        String verifiedContentType = documentValidator.validateAndDetectContentType(
                extension, file::getInputStream, maxFileSizeBytes
        );

        StoredResumeObject stored;
        try (InputStream contentStream = file.getInputStream()) {
            stored = resumeStorageService.store(userId, originalName, contentStream);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store resume binary.", ex);
        }

        try {
            if (primary) {
                resumeRepository.findByUserIdAndPrimaryTrue(userId).ifPresent(existing -> {
                    existing.setPrimary(false);
                    resumeRepository.save(existing);
                });
            }

            User user = userRepository.getReferenceById(userId);
            Resume resume = new Resume();
            resume.setUser(user);
            resume.setFileName(originalName);
            resume.setContentType(verifiedContentType);
            resume.setFileSizeBytes(stored.fileSizeBytes());
            resume.setStorageProvider(stored.storageProvider());
            resume.setStorageKey(stored.storageKey());
            resume.setChecksumSha256(stored.checksumSha256());
            resume.setPrimary(primary || resumeRepository.findByUserIdOrderByUploadedAtDesc(userId).isEmpty());
            resume.setParseStatus(ResumeParseStatus.PENDING);

            Resume saved = resumeRepository.saveAndFlush(resume);
            profileCompletionService.recalculate(userId);
            return toResponse(saved);
        } catch (RuntimeException ex) {
            cleanupStoredFileOnRollback(stored.storageKey());
            throw ex;
        }
    }

    @Transactional
    public ResumeResponse setPrimary(UUID userId, UUID resumeId) {
        Resume target = resumeRepository.findByIdAndUserId(resumeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Resume not found."));

        if (!target.isPrimary()) {
            UUID targetId = target.getId();
            resumeRepository.findByUserIdAndPrimaryTrue(userId).ifPresent(existing -> {
                if (!existing.getId().equals(targetId)) {
                    existing.setPrimary(false);
                    resumeRepository.save(existing);
                }
            });
            target.setPrimary(true);
            target = resumeRepository.saveAndFlush(target);
            if (jobMatchRepository != null) {
                jobMatchRepository.markLatestStaleByUserId(userId);
            }
            profileCompletionService.recalculate(userId);
        }
        return toResponse(target);
    }

    @Transactional(readOnly = true)
    public ResumeDownload download(UUID userId, UUID resumeId) {
        Resume resume = resumeRepository.findByIdAndUserId(resumeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Resume not found."));

        try (InputStream in = resumeStorageService.load(resume.getStorageKey())) {
            return new ResumeDownload(toResponse(resume), in.readAllBytes());
        } catch (IOException ex) {
            throw new ResourceNotFoundException("Resume file content is unavailable.");
        }
    }

    @Transactional
    public void delete(UUID userId, UUID resumeId) {
        Resume resume = resumeRepository.findByIdAndUserId(resumeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Resume not found."));
        String storageKey = resume.getStorageKey();

        try {
            resumeStorageService.delete(storageKey);
        } catch (IOException ex) {
            log.warn("Resume storage deletion failed for resumeId={}: {}", resumeId, ex.getMessage());
            throw new IllegalStateException("Unable to delete resume from storage. Please retry.", ex);
        }

        resumeRepository.delete(resume);
        resumeRepository.flush();
        profileCompletionService.recalculate(userId);
    }

    private void cleanupStoredFileOnRollback(String storageKey) {
        try {
            resumeStorageService.delete(storageKey);
        } catch (IOException ex) {
            log.warn("Failed to clean up newly stored resume object after DB failure: {}", ex.getMessage());
        }
    }

    private static String sanitizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new BusinessValidationException("Resume filename is required.");
        }
        String baseName = Paths.get(originalFilename).getFileName().toString().trim();
        if (baseName.isEmpty() || baseName.contains("..")) {
            throw new BusinessValidationException("Invalid resume filename.");
        }
        return baseName;
    }

    private static String extractExtension(String filename) {
        int idx = filename.lastIndexOf('.');
        if (idx < 0 || idx == filename.length() - 1) {
            throw new BusinessValidationException("Resume file must have a .pdf, .doc, or .docx extension.");
        }
        return filename.substring(idx + 1).toLowerCase(Locale.ROOT);
    }

    private static ResumeResponse toResponse(Resume r) {
        return new ResumeResponse(
                r.getId(),
                r.getFileName(),
                r.getContentType(),
                r.getFileSizeBytes(),
                r.getStorageProvider(),
                r.getChecksumSha256(),
                r.getUploadedAt(),
                r.isPrimary(),
                r.getParseStatus(),
                r.getParsedAt()
        );
    }
}
