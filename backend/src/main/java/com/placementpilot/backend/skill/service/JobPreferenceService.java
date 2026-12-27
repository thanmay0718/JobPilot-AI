package com.placementpilot.backend.skill.service;

import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.profile.service.ProfileCompletionService;
import com.placementpilot.backend.skill.dto.JobPreferencesRequest;
import com.placementpilot.backend.skill.dto.JobPreferencesResponse;
import com.placementpilot.backend.skill.dto.PreferredLocationDto;
import com.placementpilot.backend.skill.dto.PreferredRoleDto;
import com.placementpilot.backend.skill.entity.JobPreference;
import com.placementpilot.backend.skill.entity.PreferredLocation;
import com.placementpilot.backend.skill.entity.PreferredRole;
import com.placementpilot.backend.skill.entity.RemotePreference;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.skill.repository.PreferredLocationRepository;
import com.placementpilot.backend.skill.repository.PreferredRoleRepository;
import com.placementpilot.backend.user.entity.User;
import com.placementpilot.backend.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class JobPreferenceService {

    private final JobPreferenceRepository jobPreferenceRepository;
    private final PreferredRoleRepository preferredRoleRepository;
    private final PreferredLocationRepository preferredLocationRepository;
    private final UserRepository userRepository;
    private final ProfileCompletionService profileCompletionService;
    private JobMatchRepository jobMatchRepository;

    @Autowired(required = false)
    public void setJobMatchRepository(JobMatchRepository jobMatchRepository) {
        this.jobMatchRepository = jobMatchRepository;
    }

    public JobPreferenceService(
            JobPreferenceRepository jobPreferenceRepository,
            PreferredRoleRepository preferredRoleRepository,
            PreferredLocationRepository preferredLocationRepository,
            UserRepository userRepository,
            ProfileCompletionService profileCompletionService
    ) {
        this.jobPreferenceRepository = jobPreferenceRepository;
        this.preferredRoleRepository = preferredRoleRepository;
        this.preferredLocationRepository = preferredLocationRepository;
        this.userRepository = userRepository;
        this.profileCompletionService = profileCompletionService;
    }

    @Transactional(readOnly = true)
    public JobPreferencesResponse getPreferences(UUID userId) {
        JobPreference pref = jobPreferenceRepository.findByUserId(userId).orElse(null);
        List<PreferredRoleDto> roles = preferredRoleRepository.findByUserIdOrderByPriorityRankAsc(userId).stream()
                .map(r -> new PreferredRoleDto(r.getRoleCategory(), r.getCustomRoleLabel(), r.getPriorityRank()))
                .toList();
        List<PreferredLocationDto> locations = preferredLocationRepository.findByUserId(userId).stream()
                .map(l -> new PreferredLocationDto(l.getCity(), l.getState(), l.getCountryCode(), l.isRemoteRegion()))
                .toList();

        if (pref == null) {
            return new JobPreferencesResponse(
                    RemotePreference.ANY,
                    null,
                    null,
                    "INR",
                    (short) 70,
                    null,
                    roles,
                    locations
            );
        }

        return new JobPreferencesResponse(
                pref.getRemotePreference(),
                pref.getMinExpectedSalary(),
                pref.getMaxExpectedSalary(),
                pref.getSalaryCurrency(),
                pref.getMinMatchScore(),
                pref.getNoticePeriodDays(),
                roles,
                locations
        );
    }

    @Transactional
    public JobPreferencesResponse updatePreferences(UUID userId, JobPreferencesRequest request) {
        validateSalaryRange(request);
        validateUniqueRoles(request.preferredRoles());
        validateUniqueLocations(request.preferredLocations());

        User user = userRepository.getReferenceById(userId);
        JobPreference pref = jobPreferenceRepository.findByUserId(userId)
                .orElseGet(() -> {
                    JobPreference created = new JobPreference();
                    created.setUser(user);
                    return created;
                });

        pref.setRemotePreference(request.remotePreference());
        pref.setMinExpectedSalary(request.minExpectedSalary());
        pref.setMaxExpectedSalary(request.maxExpectedSalary());
        pref.setSalaryCurrency(request.salaryCurrency());
        pref.setMinMatchScore(request.minMatchScore());
        pref.setNoticePeriodDays(request.noticePeriodDays());
        jobPreferenceRepository.save(pref);

        if (request.preferredRoles() != null) {
            preferredRoleRepository.deleteByUserId(userId);
            preferredRoleRepository.flush();
            for (PreferredRoleDto dto : request.preferredRoles()) {
                PreferredRole role = new PreferredRole();
                role.setUser(user);
                role.setRoleCategory(dto.roleCategory());
                role.setCustomRoleLabel(dto.customRoleLabel());
                role.setPriorityRank(dto.priorityRank());
                preferredRoleRepository.save(role);
            }
        }

        if (request.preferredLocations() != null) {
            preferredLocationRepository.deleteByUserId(userId);
            preferredLocationRepository.flush();
            for (PreferredLocationDto dto : request.preferredLocations()) {
                PreferredLocation loc = new PreferredLocation();
                loc.setUser(user);
                loc.setCity(dto.city());
                loc.setState(dto.state());
                loc.setCountryCode(dto.countryCode());
                loc.setRemoteRegion(dto.remoteRegion());
                preferredLocationRepository.save(loc);
            }
        }

        if (jobMatchRepository != null) {
            jobMatchRepository.markLatestStaleByUserId(userId);
        }
        profileCompletionService.recalculate(userId);
        return getPreferences(userId);
    }

    private static void validateSalaryRange(JobPreferencesRequest request) {
        if (request.minExpectedSalary() != null
                && request.maxExpectedSalary() != null
                && request.minExpectedSalary().compareTo(request.maxExpectedSalary()) > 0) {
            throw new BusinessValidationException("Minimum expected salary cannot exceed maximum expected salary.");
        }
    }

    private static void validateUniqueRoles(List<PreferredRoleDto> roles) {
        if (roles == null) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (PreferredRoleDto role : roles) {
            if (role.roleCategory() == null && role.customRoleLabel() == null) {
                throw new BusinessValidationException("Preferred role requires either roleCategory or customRoleLabel.");
            }
            String key = role.roleCategory() != null
                    ? "CAT:" + role.roleCategory().name()
                    : "CUSTOM:" + role.customRoleLabel().toLowerCase(Locale.ROOT);
            if (!seen.add(key)) {
                throw new BusinessValidationException("Duplicate preferred role: "
                        + (role.roleCategory() != null ? role.roleCategory() : role.customRoleLabel()));
            }
        }
    }

    private static void validateUniqueLocations(List<PreferredLocationDto> locations) {
        if (locations == null) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (PreferredLocationDto loc : locations) {
            String key = loc.city().toLowerCase(Locale.ROOT) + "|" + loc.countryCode().toUpperCase(Locale.ROOT);
            if (!seen.add(key)) {
                throw new BusinessValidationException("Duplicate preferred location: " + loc.city());
            }
        }
    }
}
