package com.placementpilot.backend.job.repository;

import com.placementpilot.backend.job.entity.JobLocation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface JobLocationRepository extends JpaRepository<JobLocation, UUID> {

    List<JobLocation> findByJobId(UUID jobId);

    List<JobLocation> findByJobIdIn(Collection<UUID> jobIds);
}
