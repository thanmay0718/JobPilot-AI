package com.placementpilot.backend.skill.repository;

import com.placementpilot.backend.skill.entity.PreferredRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PreferredRoleRepository extends JpaRepository<PreferredRole, UUID> {

    List<PreferredRole> findByUserIdOrderByPriorityRankAsc(UUID userId);

    void deleteByUserId(UUID userId);
}
