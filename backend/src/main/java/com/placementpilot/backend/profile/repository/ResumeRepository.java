package com.placementpilot.backend.profile.repository;

import com.placementpilot.backend.profile.entity.Resume;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResumeRepository extends JpaRepository<Resume, UUID> {

    List<Resume> findByUserIdOrderByUploadedAtDesc(UUID userId);

    Optional<Resume> findByUserIdAndPrimaryTrue(UUID userId);

    Optional<Resume> findByIdAndUserId(UUID id, UUID userId);

    Optional<Resume> findByStorageKey(String storageKey);
}
