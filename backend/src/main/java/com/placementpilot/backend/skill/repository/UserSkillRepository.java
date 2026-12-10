package com.placementpilot.backend.skill.repository;

import com.placementpilot.backend.skill.entity.UserSkill;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserSkillRepository extends JpaRepository<UserSkill, UUID> {

    List<UserSkill> findByUserId(UUID userId);

    @Query("SELECT us FROM UserSkill us JOIN FETCH us.skill WHERE us.user.id = :userId ORDER BY us.primary DESC, us.createdAt ASC")
    List<UserSkill> findByUserIdWithSkill(@Param("userId") UUID userId);

    Optional<UserSkill> findByIdAndUserId(UUID id, UUID userId);

    Optional<UserSkill> findByUserIdAndSkillId(UUID userId, UUID skillId);

    boolean existsByUserIdAndSkillId(UUID userId, UUID skillId);
}
