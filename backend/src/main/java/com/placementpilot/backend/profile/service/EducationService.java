package com.placementpilot.backend.profile.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.profile.dto.EducationRequest;
import com.placementpilot.backend.profile.dto.EducationResponse;
import com.placementpilot.backend.profile.entity.Education;
import com.placementpilot.backend.profile.repository.EducationRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class EducationService {

    private final EducationRepository educationRepository;
    private final UserRepository userRepository;
    private final ProfileCompletionService profileCompletionService;

    public EducationService(
            EducationRepository educationRepository,
            UserRepository userRepository,
            ProfileCompletionService profileCompletionService
    ) {
        this.educationRepository = educationRepository;
        this.userRepository = userRepository;
        this.profileCompletionService = profileCompletionService;
    }

    @Transactional(readOnly = true)
    public List<EducationResponse> list(UUID userId) {
        return educationRepository.findByUserIdOrderByEndDateDesc(userId).stream()
                .map(EducationService::toResponse)
                .toList();
    }

    @Transactional
    public EducationResponse create(UUID userId, EducationRequest request) {
        validate(request);
        User user = userRepository.getReferenceById(userId);
        Education entity = new Education();
        entity.setUser(user);
        apply(entity, request);
        Education saved = educationRepository.save(entity);
        profileCompletionService.recalculate(userId);
        return toResponse(saved);
    }

    @Transactional
    public EducationResponse update(UUID userId, UUID id, EducationRequest request) {
        validate(request);
        Education entity = educationRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Education record not found."));
        apply(entity, request);
        Education saved = educationRepository.save(entity);
        profileCompletionService.recalculate(userId);
        return toResponse(saved);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        Education entity = educationRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Education record not found."));
        educationRepository.delete(entity);
        educationRepository.flush();
        profileCompletionService.recalculate(userId);
    }

    private static void validate(EducationRequest request) {
        validateDates(request.startDate(), request.endDate(), request.current());
        ProfileService.validateAcademicScore(request.gradeValue(), request.gradeScale());
    }

    private static void validateDates(LocalDate startDate, LocalDate endDate, boolean current) {
        if (current && endDate != null) {
            throw new BusinessValidationException("Currently studying education record must not have an end date.");
        }
        if (startDate != null && endDate != null && endDate.isBefore(startDate)) {
            throw new BusinessValidationException("End date cannot be earlier than start date.");
        }
    }

    private static void apply(Education entity, EducationRequest request) {
        entity.setInstitutionName(request.institutionName());
        entity.setDegree(request.degree());
        entity.setFieldOfStudy(request.fieldOfStudy());
        entity.setStartDate(request.startDate());
        entity.setEndDate(request.endDate());
        entity.setCurrent(request.current());
        entity.setGradeValue(request.gradeValue());
        entity.setGradeScale(request.gradeScale());
        entity.setDescription(request.description());
    }

    private static EducationResponse toResponse(Education e) {
        return new EducationResponse(
                e.getId(),
                e.getInstitutionName(),
                e.getDegree(),
                e.getFieldOfStudy(),
                e.getStartDate(),
                e.getEndDate(),
                e.isCurrent(),
                e.getGradeValue(),
                e.getGradeScale(),
                e.getDescription()
        );
    }
}
