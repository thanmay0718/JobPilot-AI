package com.placementpilot.backend.skill.repository;

import com.placementpilot.backend.skill.entity.UserSkill;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface UserSkillRepository extends JpaRepository<UserSkill, UUID> {

    List<UserSkill> findByUserId(UUID userId);

    boolean existsByUserIdAndSkillId(UUID userId, UUID skillId);
}
