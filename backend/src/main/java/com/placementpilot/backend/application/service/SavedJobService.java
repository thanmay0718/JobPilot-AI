package com.placementpilot.backend.application.service;

import com.placementpilot.backend.application.dto.ApplicationDtos.SaveJobRequest;
import com.placementpilot.backend.application.dto.ApplicationDtos.SavedJobResponse;
import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.application.entity.SavedJob;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.application.repository.SavedJobRepository;
import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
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
        return listSavedJobs(userId, null, null, null, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<SavedJobResponse> listSavedJobs(
            UUID userId,
            String query,
            String jobStatusFilter,
            Boolean appliedFilter,
            String sortBy,
            Pageable pageable
    ) {
        int pageSize = Math.min(Math.max(1, pageable.getPageSize()), 100);
        int pageNum = Math.max(0, pageable.getPageNumber());
        Sort sort = resolveSort(sortBy);
        Pageable effective = PageRequest.of(pageNum, pageSize, sort);

        Specification<SavedJob> spec = (root, cq, cb) -> {
            List<Predicate> preds = new ArrayList<>();
            preds.add(cb.equal(root.get("user").get("id"), userId));

            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
                preds.add(cb.or(
                        cb.like(cb.lower(root.get("job").get("title")), pattern),
                        cb.like(cb.lower(root.get("job").get("company").get("name")), pattern)
                ));
            }
            if (jobStatusFilter != null && !jobStatusFilter.isBlank()) {
                String norm = jobStatusFilter.trim().toUpperCase(Locale.ROOT);
                if ("ACTIVE".equals(norm)) {
                    preds.add(cb.equal(root.get("job").get("status"), JobStatus.ACTIVE));
                } else if ("EXPIRED".equals(norm) || "INACTIVE".equals(norm)) {
                    preds.add(cb.notEqual(root.get("job").get("status"), JobStatus.ACTIVE));
                }
            }
            if (appliedFilter != null) {
                Subquery<UUID> appSub = cq.subquery(UUID.class);
                Root<Application> appRoot = appSub.from(Application.class);
                appSub.select(appRoot.get("job").get("id"))
                        .where(cb.equal(appRoot.get("user").get("id"), userId));
                if (appliedFilter) {
                    preds.add(root.get("job").get("id").in(appSub));
                } else {
                    preds.add(cb.not(root.get("job").get("id").in(appSub)));
                }
            }
            return cb.and(preds.toArray(new Predicate[0]));
        };

        return savedJobRepository.findAll(spec, effective).map(s -> toResponse(s, userId));
    }

    @Transactional(readOnly = true)
    public List<UUID> findSavedJobIds(UUID userId, Collection<UUID> jobIds) {
        if (jobIds == null || jobIds.isEmpty()) {
            return List.of();
        }
        if (jobIds.size() > 100) {
            throw new BusinessValidationException("At most 100 job IDs can be checked per request.");
        }
        return savedJobRepository.findSavedJobIdsIn(userId, jobIds);
    }

    private static Sort resolveSort(String sortBy) {
        if (sortBy == null || sortBy.isBlank()) {
            return Sort.by(Sort.Order.desc("savedAt"), Sort.Order.asc("id"));
        }
        return switch (sortBy.trim().toLowerCase(Locale.ROOT)) {
            case "company_asc", "company" -> Sort.by(Sort.Order.asc("job.company.name"), Sort.Order.desc("savedAt"), Sort.Order.asc("id"));
            case "title_asc", "title" -> Sort.by(Sort.Order.asc("job.title"), Sort.Order.desc("savedAt"), Sort.Order.asc("id"));
            default -> Sort.by(Sort.Order.desc("savedAt"), Sort.Order.asc("id"));
        };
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
