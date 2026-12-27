package com.placementpilot.backend.skill.service;

import com.placementpilot.backend.common.exception.ResourceConflictException;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.profile.service.ProfileCompletionService;
import com.placementpilot.backend.skill.dto.UserSkillRequest;
import com.placementpilot.backend.skill.dto.UserSkillResponse;
import com.placementpilot.backend.skill.entity.Skill;
import com.placementpilot.backend.skill.entity.UserSkill;
import com.placementpilot.backend.skill.repository.SkillRepository;
import com.placementpilot.backend.skill.repository.UserSkillRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class UserSkillService {

    private final UserSkillRepository userSkillRepository;
    private final SkillRepository skillRepository;
    private final UserRepository userRepository;
    private final ProfileCompletionService profileCompletionService;
    private JobMatchRepository jobMatchRepository;

    @Autowired(required = false)
    public void setJobMatchRepository(JobMatchRepository jobMatchRepository) {
        this.jobMatchRepository = jobMatchRepository;
    }

    public UserSkillService(
            UserSkillRepository userSkillRepository,
            SkillRepository skillRepository,
            UserRepository userRepository,
            ProfileCompletionService profileCompletionService
    ) {
        this.userSkillRepository = userSkillRepository;
        this.skillRepository = skillRepository;
        this.userRepository = userRepository;
        this.profileCompletionService = profileCompletionService;
    }

    @Transactional(readOnly = true)
    public List<UserSkillResponse> list(UUID userId) {
        return userSkillRepository.findByUserIdWithSkill(userId).stream()
                .map(UserSkillService::toResponse)
                .toList();
    }

    @Transactional
    public UserSkillResponse add(UUID userId, UserSkillRequest request) {
        Skill skill = resolveOrCreateSkill(request);
        if (userSkillRepository.existsByUserIdAndSkillId(userId, skill.getId())) {
            throw new ResourceConflictException("Skill is already associated with your profile.");
        }

        User user = userRepository.getReferenceById(userId);
        UserSkill entity = new UserSkill();
        entity.setUser(user);
        entity.setSkill(skill);
        entity.setProficiencyLevel(request.proficiencyLevel());
        entity.setYearsOfExperience(request.yearsOfExperience());
        entity.setPrimary(request.primary());

        UserSkill saved = userSkillRepository.save(entity);
        if (jobMatchRepository != null) {
            jobMatchRepository.markLatestStaleByUserId(userId);
        }
        profileCompletionService.recalculate(userId);
        return toResponse(saved);
    }

    @Transactional
    public UserSkillResponse update(UUID userId, UUID id, UserSkillRequest request) {
        UserSkill entity = userSkillRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Skill association not found."));

        Skill targetSkill = resolveOrCreateSkill(request);
        if (!entity.getSkill().getId().equals(targetSkill.getId())
                && userSkillRepository.existsByUserIdAndSkillId(userId, targetSkill.getId())) {
            throw new ResourceConflictException("Skill is already associated with your profile.");
        }

        entity.setSkill(targetSkill);
        entity.setProficiencyLevel(request.proficiencyLevel());
        entity.setYearsOfExperience(request.yearsOfExperience());
        entity.setPrimary(request.primary());

        UserSkill saved = userSkillRepository.save(entity);
        if (jobMatchRepository != null) {
            jobMatchRepository.markLatestStaleByUserId(userId);
        }
        profileCompletionService.recalculate(userId);
        return toResponse(saved);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        UserSkill entity = userSkillRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Skill association not found."));
        userSkillRepository.delete(entity);
        userSkillRepository.flush();
        if (jobMatchRepository != null) {
            jobMatchRepository.markLatestStaleByUserId(userId);
        }
        profileCompletionService.recalculate(userId);
    }

    private Skill resolveOrCreateSkill(UserSkillRequest request) {
        String normalized = normalizeSkillName(request.skillName());
        return skillRepository.findByNormalizedName(normalized)
                .orElseGet(() -> {
                    Skill skill = new Skill();
                    skill.setName(request.skillName());
                    skill.setNormalizedName(normalized);
                    skill.setCategory(request.category());
                    return skillRepository.saveAndFlush(skill);
                });
    }

    public static String normalizeSkillName(String name) {
        return name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "_");
    }

    private static UserSkillResponse toResponse(UserSkill us) {
        return new UserSkillResponse(
                us.getId(),
                us.getSkill().getId(),
                us.getSkill().getName(),
                us.getSkill().getNormalizedName(),
                us.getSkill().getCategory(),
                us.getProficiencyLevel(),
                us.getYearsOfExperience(),
                us.isPrimary()
        );
    }
}
