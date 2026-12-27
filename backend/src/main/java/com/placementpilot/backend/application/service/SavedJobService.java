package com.placementpilot.backend.application.service;

import com.placementpilot.backend.application.dto.ApplicationDtos.SaveJobRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.SavedJobResponse;
import com.placementpilot.backend.application.entity.SavedJob;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.application.repository.SavedJobRepository;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
public class SavedJobService {

    private final SavedJobRepository savedJobRepository;
    private final ApplicationRepository applicationRepository;
    private final JobRepository jobRepository;
    private final UserRepository userRepository;

    public SavedJobService(
            SavedJobRepository savedJobRepository,
            ApplicationRepository applicationRepository,
            JobRepository jobRepository,
            UserRepository userRepository
    ) {
        this.savedJobRepository = savedJobRepository;
        this.applicationRepository = applicationRepository;
        this.jobRepository = jobRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public SavedJobResponse saveJob(UUID userId, SaveJobRequest request) {
        Job job = jobRepository.findById(request.jobId())
                .orElseThrow(() -> new ResourceNotFoundException("Job not found."));

        SavedJob existing = savedJobRepository.findByUserIdAndJobId(userId, job.getId()).orElse(null);
        if (existing != null) {
            if (request.notes() != null) {
                existing.setNotes(request.notes());
                existing = savedJobRepository.saveAndFlush(existing);
            }
            return toResponse(existing, userId);
        }

        try {
            User user = userRepository.getReferenceById(userId);
            SavedJob saved = new SavedJob();
            saved.setUser(user);
            saved.setJob(job);
            saved.setNotes(request.notes());
            saved.setSavedAt(Instant.now());
            saved = savedJobRepository.saveAndFlush(saved);
            return toResponse(saved, userId);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent duplicate save: return existing record idempotently.
            SavedJob concurrent = savedJobRepository.findByUserIdAndJobId(userId, job.getId())
                    .orElseThrow(() -> ex);
            return toResponse(concurrent, userId);
        }
    }

    @Transactional(readOnly = true)
    public Page<SavedJobResponse> listSavedJobs(UUID userId, Pageable pageable) {
        return savedJobRepository.findByUserIdOrderBySavedAtDesc(userId, pageable)
                .map(s -> toResponse(s, userId));
    }

    @Transactional
    public void removeSavedJob(UUID userId, UUID jobId) {
        savedJobRepository.deleteByUserIdAndJobId(userId, jobId);
    }

    private SavedJobResponse toResponse(SavedJob s, UUID userId) {
        Job job = s.getJob();
        boolean applied = applicationRepository.existsByUserIdAndJobId(userId, job.getId());
        return new SavedJobResponse(
                s.getId(),
                job.getId(),
                job.getTitle(),
                job.getCompany() != null ? job.getCompany().getName() : null,
                job.getStatus().name(),
                job.getCanonicalUrl(),
                s.getNotes(),
                applied,
                s.getSavedAt()
        );
    }
}
