package com.placementpilot.backend.profile.repository;

import com.placementpilot.backend.profile.entity.ResumeCollection;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ResumeCollectionRepository extends JpaRepository<ResumeCollection, UUID> {

    Optional<ResumeCollection> findByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT rc FROM ResumeCollection rc WHERE rc.id = :id AND rc.user.id = :userId")
    Optional<ResumeCollection> findByIdAndUserIdForUpdate(@Param("id") UUID id, @Param("userId") UUID userId);
}
