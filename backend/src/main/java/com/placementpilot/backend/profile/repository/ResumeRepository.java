package com.placementpilot.backend.profile.repository;

import com.placementpilot.backend.profile.entity.Resume;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResumeRepository extends JpaRepository<Resume, UUID> {

    List<Resume> findByUserIdOrderByUploadedAtDesc(UUID userId);

    List<Resume> findByCollectionIdAndUserIdOrderByVersionNumberDesc(UUID collectionId, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Resume r WHERE r.user.id = :userId")
    List<Resume> findAllByUserIdForUpdate(@Param("userId") UUID userId);

    Optional<Resume> findByUserIdAndPrimaryTrue(UUID userId);

    Optional<Resume> findByIdAndUserId(UUID id, UUID userId);

    Optional<Resume> findByStorageKey(String storageKey);
}
