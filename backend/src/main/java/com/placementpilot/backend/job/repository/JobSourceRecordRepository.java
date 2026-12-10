package com.placementpilot.backend.job.repository;

import com.placementpilot.backend.job.entity.JobSourceRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JobSourceRecordRepository extends JpaRepository<JobSourceRecord, UUID> {

    Optional<JobSourceRecord> findByJobSourceIdAndExternalJobId(UUID jobSourceId, String externalJobId);

    List<JobSourceRecord> findByJobId(UUID jobId);
}
