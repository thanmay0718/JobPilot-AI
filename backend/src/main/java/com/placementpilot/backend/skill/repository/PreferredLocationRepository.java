package com.placementpilot.backend.skill.repository;

import com.placementpilot.backend.skill.entity.PreferredLocation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PreferredLocationRepository extends JpaRepository<PreferredLocation, UUID> {

    List<PreferredLocation> findByUserId(UUID userId);

    void deleteByUserId(UUID userId);
}
