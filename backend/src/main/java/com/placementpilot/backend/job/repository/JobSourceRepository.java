package com.placementpilot.backend.job.repository;

import com.placementpilot.backend.job.entity.JobSource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface JobSourceRepository extends JpaRepository<JobSource, UUID> {

    Optional<JobSource> findBySourceCode(String sourceCode);
}
