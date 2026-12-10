package com.placementpilot.backend.profile.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.profile.dto.ProjectRequest;
import com.placementpilot.backend.profile.dto.ProjectResponse;
import com.placementpilot.backend.profile.entity.Project;
import com.placementpilot.backend.profile.repository.ProjectRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;

    public ProjectService(ProjectRepository projectRepository, UserRepository userRepository) {
        this.projectRepository = projectRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> list(UUID userId) {
        return projectRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(ProjectService::toResponse)
                .toList();
    }

    @Transactional
    public ProjectResponse create(UUID userId, ProjectRequest request) {
        validate(request);
        User user = userRepository.getReferenceById(userId);
        Project entity = new Project();
        entity.setUser(user);
        apply(entity, request);
        return toResponse(projectRepository.save(entity));
    }

    @Transactional
    public ProjectResponse update(UUID userId, UUID id, ProjectRequest request) {
        validate(request);
        Project entity = projectRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Project record not found."));
        apply(entity, request);
        return toResponse(projectRepository.save(entity));
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        Project entity = projectRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Project record not found."));
        projectRepository.delete(entity);
    }

    private static void validate(ProjectRequest request) {
        if (request.current() && request.endDate() != null) {
            throw new BusinessValidationException("Currently active project must not have an end date.");
        }
        if (request.startDate() != null && request.endDate() != null && request.endDate().isBefore(request.startDate())) {
            throw new BusinessValidationException("End date cannot be earlier than start date.");
        }
    }

    private static void apply(Project entity, ProjectRequest request) {
        entity.setTitle(request.title());
        entity.setSummary(request.summary());
        entity.setTechStackSummary(request.techStackSummary());
        entity.setRepositoryUrl(request.repositoryUrl());
        entity.setLiveUrl(request.liveUrl());
        entity.setStartDate(request.startDate());
        entity.setEndDate(request.endDate());
        entity.setCurrent(request.current());
    }

    private static ProjectResponse toResponse(Project p) {
        return new ProjectResponse(
                p.getId(),
                p.getTitle(),
                p.getSummary(),
                p.getTechStackSummary(),
                p.getRepositoryUrl(),
                p.getLiveUrl(),
                p.getStartDate(),
                p.getEndDate(),
                p.isCurrent()
        );
    }
}
