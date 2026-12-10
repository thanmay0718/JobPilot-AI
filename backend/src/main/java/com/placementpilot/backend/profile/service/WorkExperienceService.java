package com.placementpilot.backend.profile.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.profile.dto.WorkExperienceRequest;
import com.placementpilot.backend.profile.dto.WorkExperienceResponse;
import com.placementpilot.backend.profile.entity.WorkExperience;
import com.placementpilot.backend.profile.repository.WorkExperienceRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class WorkExperienceService {

    private final WorkExperienceRepository workExperienceRepository;
    private final UserRepository userRepository;

    public WorkExperienceService(
            WorkExperienceRepository workExperienceRepository,
            UserRepository userRepository
    ) {
        this.workExperienceRepository = workExperienceRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<WorkExperienceResponse> list(UUID userId) {
        return workExperienceRepository.findByUserIdOrderByStartDateDesc(userId).stream()
                .map(WorkExperienceService::toResponse)
                .toList();
    }

    @Transactional
    public WorkExperienceResponse create(UUID userId, WorkExperienceRequest request) {
        validate(request);
        User user = userRepository.getReferenceById(userId);
        WorkExperience entity = new WorkExperience();
        entity.setUser(user);
        apply(entity, request);
        return toResponse(workExperienceRepository.save(entity));
    }

    @Transactional
    public WorkExperienceResponse update(UUID userId, UUID id, WorkExperienceRequest request) {
        validate(request);
        WorkExperience entity = workExperienceRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Work experience record not found."));
        apply(entity, request);
        return toResponse(workExperienceRepository.save(entity));
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        WorkExperience entity = workExperienceRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Work experience record not found."));
        workExperienceRepository.delete(entity);
    }

    private static void validate(WorkExperienceRequest request) {
        if (request.current() && request.endDate() != null) {
            throw new BusinessValidationException("Current employment record must not have an end date.");
        }
        if (request.endDate() != null && request.endDate().isBefore(request.startDate())) {
            throw new BusinessValidationException("End date cannot be earlier than start date.");
        }
    }

    private static void apply(WorkExperience entity, WorkExperienceRequest request) {
        entity.setCompanyName(request.companyName());
        entity.setJobTitle(request.jobTitle());
        entity.setEmploymentType(request.employmentType());
        entity.setLocation(request.location());
        entity.setRemote(request.remote());
        entity.setStartDate(request.startDate());
        entity.setEndDate(request.endDate());
        entity.setCurrent(request.current());
        entity.setDescription(request.description());
    }

    private static WorkExperienceResponse toResponse(WorkExperience e) {
        return new WorkExperienceResponse(
                e.getId(),
                e.getCompanyName(),
                e.getJobTitle(),
                e.getEmploymentType(),
                e.getLocation(),
                e.isRemote(),
                e.getStartDate(),
                e.getEndDate(),
                e.isCurrent(),
                e.getDescription()
        );
    }
}
