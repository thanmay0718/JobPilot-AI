package com.placementpilot.backend.user.repository;

import com.placementpilot.backend.user.entity.EmailVerificationToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface EmailVerificationTokenRepository extends JpaRepository<EmailVerificationToken, UUID> {

    Optional<EmailVerificationToken> findByTokenHash(String tokenHash);

    Optional<EmailVerificationToken> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            UPDATE EmailVerificationToken t
               SET t.invalidatedAt = :now
             WHERE t.user.id = :userId
               AND t.usedAt IS NULL
               AND t.invalidatedAt IS NULL
            """)
    int invalidateActiveTokensForUser(@Param("userId") UUID userId, @Param("now") Instant now);
}
