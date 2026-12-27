package com.placementpilot.backend.job.service;

import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.common.model.RoleCategory;
import com.placementpilot.backend.job.collection.normalization.LocationNormalizer;
import com.placementpilot.backend.job.dto.JobCollectionDtos.AdminJobResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.EligibilityStatus;
import com.placementpilot.backend.job.dto.JobCollectionDtos.EligibleJobResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.JobFilterOptionsResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.JobLocationResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.JobObservationResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.PublicJobDetailResponse;
import com.placementpilot.backend.job.dto.JobCollectionDtos.PublicJobSummaryResponse;
import com.placementpilot.backend.job.entity.DedupDecision;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobSourceRecord;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.job.repository.JobSourceRecordRepository;
import com.placementpilot.backend.profile.entity.ExperienceLevel;
import com.placementpilot.backend.profile.entity.UserProfile;
import com.placementpilot.backend.profile.repository.UserProfileRepository;
import com.placementpilot.backend.skill.entity.JobPreference;
import com.placementpilot.backend.skill.entity.PreferredLocation;
import com.placementpilot.backend.skill.entity.PreferredRole;
import com.placementpilot.backend.skill.entity.RemotePreference;
import com.placementpilot.backend.skill.repository.JobPreferenceRepository;
import com.placementpilot.backend.skill.repository.PreferredLocationRepository;
import com.placementpilot.backend.skill.repository.PreferredRoleRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Read-only query service for canonical jobs, locations, and source observations.
 * Batch-loads {@link JobLocation}s per page to avoid N+1 queries.
 */
@Service
@Transactional(readOnly = true)
public class JobQueryService {

    private static final List<DedupDecision> FLAGGED_DECISIONS = List.of(
            DedupDecision.POSSIBLE_DUPLICATE,
            DedupDecision.MANUAL_REVIEW_REQUIRED
    );

    private final JobRepository jobRepository;
    private final JobLocationRepository jobLocationRepository;
    private final JobSourceRecordRepository jobSourceRecordRepository;
    private final JobPreferenceRepository jobPreferenceRepository;
    private final PreferredRoleRepository preferredRoleRepository;
    private final PreferredLocationRepository preferredLocationRepository;
    private final UserProfileRepository userProfileRepository;

    public JobQueryService(
            JobRepository jobRepository,
            JobLocationRepository jobLocationRepository,
            JobSourceRecordRepository jobSourceRecordRepository,
            JobPreferenceRepository jobPreferenceRepository,
            PreferredRoleRepository preferredRoleRepository,
            PreferredLocationRepository preferredLocationRepository,
            UserProfileRepository userProfileRepository
    ) {
        this.jobRepository = jobRepository;
        this.jobLocationRepository = jobLocationRepository;
        this.jobSourceRecordRepository = jobSourceRecordRepository;
        this.jobPreferenceRepository = jobPreferenceRepository;
        this.preferredRoleRepository = preferredRoleRepository;
        this.preferredLocationRepository = preferredLocationRepository;
        this.userProfileRepository = userProfileRepository;
    }

    public Page<AdminJobResponse> searchAdminJobs(
            String query,
            UUID companyId,
            String location,
            JobEmploymentType employmentType,
            WorkMode workMode,
            JobStatus status,
            Instant postedAfter,
            Pageable pageable
    ) {
        Page<Job> page = jobRepository.findAll(
                buildSpec(query, companyId != null ? List.of(companyId) : null,
                        location != null ? List.of(location) : null,
                        null, employmentType, workMode, status, postedAfter, false),
                pageable
        );
        Map<UUID, List<JobLocationResponse>> locationsByJob = loadLocationsMap(page.getContent());
        return page.map(job -> toAdminResponse(job, locationsByJob.getOrDefault(job.getId(), List.of())));
    }

    public AdminJobResponse getAdminJob(UUID jobId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));
        List<JobLocationResponse> locations = jobLocationRepository.findByJobId(jobId).stream()
                .map(JobQueryService::toLocationResponse)
                .toList();
        return toAdminResponse(job, locations);
    }

    public List<JobObservationResponse> getJobObservations(UUID jobId) {
        if (!jobRepository.existsById(jobId)) {
            throw new ResourceNotFoundException("Job not found: " + jobId);
        }
        return jobSourceRecordRepository.findByJobId(jobId).stream()
                .map(JobQueryService::toObservationResponse)
                .toList();
    }

    public Page<JobObservationResponse> listFlaggedDuplicates(Pageable pageable) {
        return jobSourceRecordRepository.findByDedupDecisionInOrderByCollectedAtDesc(FLAGGED_DECISIONS, pageable)
                .map(JobQueryService::toObservationResponse);
    }

    public Page<PublicJobSummaryResponse> searchPublicJobs(
            String query,
            UUID companyId,
            List<UUID> companyIds,
            String location,
            List<String> locations,
            List<RoleCategory> roleCategories,
            JobEmploymentType employmentType,
            WorkMode workMode,
            Instant postedAfter,
            boolean fresherOnly,
            Pageable pageable
    ) {
        List<UUID> effectiveCompanies = mergeIds(companyId, companyIds);
        List<String> effectiveLocations = mergeStrings(location, locations);
        Page<Job> page = jobRepository.findAll(
                buildSpec(query, effectiveCompanies, effectiveLocations, roleCategories,
                        employmentType, workMode, JobStatus.ACTIVE, postedAfter, fresherOnly),
                pageable
        );
        Map<UUID, List<JobLocationResponse>> locationsByJob = loadLocationsMap(page.getContent());
        return page.map(job -> toPublicSummary(job, locationsByJob.getOrDefault(job.getId(), List.of())));
    }

    /**
     * Retrieves active canonical jobs eligible for the authenticated user based on their
     * saved {@link JobPreference}, {@link PreferredRole}s, {@link PreferredLocation}s,
     * and {@link UserProfile} experience metadata. Missing optional job data is never
     * fabricated or excluded; instead it is surfaced via {@link EligibilityStatus#PARTIAL_UNKNOWN}.
     */
    public Page<EligibleJobResponse> findEligibleJobs(
            UUID userId,
            List<UUID> companyIds,
            Instant postedAfter,
            Pageable pageable
    ) {
        UserProfile profile = userProfileRepository.findByUserId(userId).orElse(null);
        JobPreference pref = jobPreferenceRepository.findByUserId(userId).orElse(null);
        List<PreferredRole> preferredRoles = preferredRoleRepository.findByUserIdOrderByPriorityRankAsc(userId);
        List<PreferredLocation> preferredLocations = preferredLocationRepository.findByUserId(userId);

        ExperienceLevel experienceLevel = profile != null && profile.getExperienceLevel() != null
                ? profile.getExperienceLevel()
                : ExperienceLevel.FRESHER;
        BigDecimal totalExperienceYears = profile != null && profile.getTotalExperienceYears() != null
                ? profile.getTotalExperienceYears()
                : BigDecimal.ZERO;
        RemotePreference remotePreference = pref != null && pref.getRemotePreference() != null
                ? pref.getRemotePreference()
                : RemotePreference.ANY;
        BigDecimal minExpectedSalary = pref != null ? pref.getMinExpectedSalary() : null;
        String prefCurrency = pref != null && pref.getSalaryCurrency() != null
                ? pref.getSalaryCurrency().trim()
                : "INR";

        List<RoleCategory> roleCategories = preferredRoles.stream()
                .map(PreferredRole::getRoleCategory)
                .filter(rc -> rc != null)
                .distinct()
                .toList();

        List<String> customRoleLabels = preferredRoles.stream()
                .map(PreferredRole::getCustomRoleLabel)
                .filter(label -> label != null && !label.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();

        Specification<Job> spec = buildEligibleSpec(
                roleCategories,
                customRoleLabels,
                preferredLocations,
                remotePreference,
                experienceLevel,
                totalExperienceYears,
                minExpectedSalary,
                prefCurrency,
                companyIds,
                postedAfter
        );

        Page<Job> page = jobRepository.findAll(spec, pageable);
        Map<UUID, List<JobLocationResponse>> locationsByJob = loadLocationsMap(page.getContent());
        return page.map(job -> toEligibleResponse(
                job,
                locationsByJob.getOrDefault(job.getId(), List.of()),
                roleCategories,
                preferredLocations,
                remotePreference,
                minExpectedSalary,
                prefCurrency
        ));
    }

    /**
     * Reuses the Task 1.8 personalized eligibility specification to return a bounded
     * page of eligible active canonical job IDs for automatic matching.
     */
    public Page<UUID> findEligibleJobIds(UUID userId, Pageable pageable) {
        UserProfile profile = userProfileRepository.findByUserId(userId).orElse(null);
        JobPreference pref = jobPreferenceRepository.findByUserId(userId).orElse(null);
        List<PreferredRole> preferredRoles = preferredRoleRepository.findByUserIdOrderByPriorityRankAsc(userId);
        List<PreferredLocation> preferredLocations = preferredLocationRepository.findByUserId(userId);

        ExperienceLevel experienceLevel = profile != null && profile.getExperienceLevel() != null
                ? profile.getExperienceLevel()
                : ExperienceLevel.FRESHER;
        BigDecimal totalExperienceYears = profile != null && profile.getTotalExperienceYears() != null
                ? profile.getTotalExperienceYears()
                : BigDecimal.ZERO;
        RemotePreference remotePreference = pref != null && pref.getRemotePreference() != null
                ? pref.getRemotePreference()
                : RemotePreference.ANY;
        BigDecimal minExpectedSalary = pref != null ? pref.getMinExpectedSalary() : null;
        String prefCurrency = pref != null && pref.getSalaryCurrency() != null
                ? pref.getSalaryCurrency().trim()
                : "INR";

        List<RoleCategory> roleCategories = preferredRoles.stream()
                .map(PreferredRole::getRoleCategory)
                .filter(rc -> rc != null)
                .distinct()
                .toList();

        List<String> customRoleLabels = preferredRoles.stream()
                .map(PreferredRole::getCustomRoleLabel)
                .filter(label -> label != null && !label.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .distinct()
                .toList();

        Specification<Job> spec = buildEligibleSpec(
                roleCategories,
                customRoleLabels,
                preferredLocations,
                remotePreference,
                experienceLevel,
                totalExperienceYears,
                minExpectedSalary,
                prefCurrency,
                null,
                null
        );

        return jobRepository.findAll(spec, pageable).map(Job::getId);
    }

    public PublicJobDetailResponse getPublicJob(UUID jobId) {
        Job job = jobRepository.findById(jobId)
                .filter(j -> j.getStatus() == JobStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Active job not found: " + jobId));
        List<JobLocationResponse> locations = jobLocationRepository.findByJobId(jobId).stream()
                .map(JobQueryService::toLocationResponse)
                .toList();
        return toPublicDetail(job, locations);
    }

    public JobFilterOptionsResponse getFilterOptions() {
        return new JobFilterOptionsResponse(
                Arrays.asList(RoleCategory.values()),
                Arrays.asList(JobEmploymentType.values()),
                Arrays.asList(WorkMode.values()),
                List.of(JobStatus.ACTIVE)
        );
    }

    private Specification<Job> buildSpec(
            String query,
            List<UUID> companyIds,
            List<String> locations,
            List<RoleCategory> roleCategories,
            JobEmploymentType employmentType,
            WorkMode workMode,
            JobStatus status,
            Instant postedAfter,
            boolean fresherOnly
    ) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (companyIds != null && !companyIds.isEmpty()) {
                predicates.add(root.get("company").get("id").in(companyIds));
            }
            if (roleCategories != null && !roleCategories.isEmpty()) {
                predicates.add(root.get("roleCategory").in(roleCategories));
            }
            if (employmentType != null) {
                predicates.add(cb.equal(root.get("employmentType"), employmentType));
            }
            if (workMode != null) {
                predicates.add(cb.equal(root.get("workMode"), workMode));
            }
            if (postedAfter != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("postedAt"), postedAfter));
            }
            if (fresherOnly) {
                predicates.add(cb.or(
                        cb.isNull(root.get("experienceMinYears")),
                        cb.lessThanOrEqualTo(root.get("experienceMinYears"), BigDecimal.ONE)
                ));
            }
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.like(root.get("normalizedTitle"), pattern));
            }
            if (locations != null && !locations.isEmpty()) {
                predicates.add(buildLocationMatchSubquery(root, cq, cb, locations, false));
            }
            if (cq.getResultType() != Long.class && cq.getResultType() != long.class) {
                root.fetch("company", JoinType.INNER);
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private Specification<Job> buildEligibleSpec(
            List<RoleCategory> roleCategories,
            List<String> customRoleLabels,
            List<PreferredLocation> preferredLocations,
            RemotePreference remotePreference,
            ExperienceLevel experienceLevel,
            BigDecimal totalExperienceYears,
            BigDecimal minExpectedSalary,
            String prefCurrency,
            List<UUID> companyIds,
            Instant postedAfter
    ) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), JobStatus.ACTIVE));

            if (companyIds != null && !companyIds.isEmpty()) {
                predicates.add(root.get("company").get("id").in(companyIds));
            }
            if (postedAfter != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("postedAt"), postedAfter));
            }
            boolean hasCats = roleCategories != null && !roleCategories.isEmpty();
            boolean hasCustoms = customRoleLabels != null && !customRoleLabels.isEmpty();
            if (hasCats || hasCustoms) {
                List<Predicate> rolePreds = new ArrayList<>();
                if (hasCats) {
                    rolePreds.add(root.get("roleCategory").in(roleCategories));
                }
                if (hasCustoms) {
                    for (String label : customRoleLabels) {
                        rolePreds.add(cb.like(root.get("normalizedTitle"), "%" + label + "%"));
                    }
                }
                predicates.add(cb.or(rolePreds.toArray(Predicate[]::new)));
            }

            // Work mode filtering — UNSPECIFIED is never excluded.
            if (remotePreference == RemotePreference.REMOTE_ONLY) {
                predicates.add(root.get("workMode").in(WorkMode.REMOTE, WorkMode.UNSPECIFIED));
            } else if (remotePreference == RemotePreference.HYBRID) {
                predicates.add(root.get("workMode").in(WorkMode.HYBRID, WorkMode.REMOTE, WorkMode.UNSPECIFIED));
            } else if (remotePreference == RemotePreference.ONSITE_ONLY) {
                predicates.add(root.get("workMode").in(WorkMode.ONSITE, WorkMode.UNSPECIFIED));
            }

            // Experience filtering — NULL bounds are never excluded.
            if (experienceLevel == ExperienceLevel.INTERN) {
                predicates.add(cb.or(
                        cb.isNull(root.get("experienceMinYears")),
                        cb.lessThanOrEqualTo(root.get("experienceMinYears"), BigDecimal.ZERO)
                ));
            } else {
                predicates.add(cb.or(
                        cb.isNull(root.get("experienceMinYears")),
                        cb.lessThanOrEqualTo(root.get("experienceMinYears"), totalExperienceYears)
                ));
            }
            predicates.add(cb.or(
                    cb.isNull(root.get("experienceMaxYears")),
                    cb.greaterThanOrEqualTo(root.get("experienceMaxYears"), totalExperienceYears)
            ));

            // Salary filtering — NULL salary or currency mismatch is never excluded.
            if (minExpectedSalary != null) {
                Predicate salaryMissing = cb.and(
                        cb.isNull(root.get("salaryMin")),
                        cb.isNull(root.get("salaryMax"))
                );
                Predicate currencyMismatch = cb.and(
                        cb.isNotNull(root.get("salaryCurrency")),
                        cb.notEqual(cb.upper(root.get("salaryCurrency")), prefCurrency.toUpperCase(Locale.ROOT))
                );
                Predicate salaryMeetsMin = cb.greaterThanOrEqualTo(
                        cb.coalesce(root.get("salaryMax"), root.get("salaryMin")),
                        minExpectedSalary
                );
                predicates.add(cb.or(salaryMissing, currencyMismatch, salaryMeetsMin));
            }

            // Preferred locations — jobs with zero JobLocation rows are never excluded.
            if (preferredLocations != null && !preferredLocations.isEmpty()) {
                List<String> cityNames = preferredLocations.stream()
                        .map(PreferredLocation::getCity)
                        .filter(c -> c != null && !c.isBlank())
                        .toList();
                boolean allowRemote = remotePreference == RemotePreference.ANY
                        || remotePreference == RemotePreference.REMOTE_ONLY
                        || preferredLocations.stream().anyMatch(PreferredLocation::isRemoteRegion);

                Subquery<UUID> anyLocSub = cq.subquery(UUID.class);
                Root<JobLocation> anyLocRoot = anyLocSub.from(JobLocation.class);
                anyLocSub.select(anyLocRoot.get("job").get("id"));
                anyLocSub.where(cb.equal(anyLocRoot.get("job").get("id"), root.get("id")));
                Predicate noLocationsAtJob = cb.not(cb.exists(anyLocSub));

                if (!cityNames.isEmpty()) {
                    Predicate locMatches = buildLocationMatchSubquery(root, cq, cb, cityNames, allowRemote);
                    predicates.add(cb.or(noLocationsAtJob, locMatches));
                } else if (allowRemote) {
                    Subquery<UUID> remoteSub = cq.subquery(UUID.class);
                    Root<JobLocation> remoteRoot = remoteSub.from(JobLocation.class);
                    remoteSub.select(remoteRoot.get("job").get("id"));
                    remoteSub.where(cb.and(
                            cb.equal(remoteRoot.get("job").get("id"), root.get("id")),
                            cb.isTrue(remoteRoot.get("remote"))
                    ));
                    predicates.add(cb.or(noLocationsAtJob, cb.exists(remoteSub)));
                }
            }

            if (cq.getResultType() != Long.class && cq.getResultType() != long.class) {
                root.fetch("company", JoinType.INNER);
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private Predicate buildLocationMatchSubquery(
            Root<Job> root,
            CriteriaQuery<?> cq,
            CriteriaBuilder cb,
            List<String> locationTokens,
            boolean includeRemote
    ) {
        Subquery<UUID> sub = cq.subquery(UUID.class);
        Root<JobLocation> locRoot = sub.from(JobLocation.class);
        sub.select(locRoot.get("job").get("id"));

        List<Predicate> tokenPredicates = new ArrayList<>();
        for (String token : locationTokens) {
            if (token == null || token.isBlank()) {
                continue;
            }
            for (String alias : LocationNormalizer.aliasesLower(token)) {
                String pattern = "%" + alias + "%";
                tokenPredicates.add(cb.like(cb.lower(locRoot.get("rawLocationText")), pattern));
                tokenPredicates.add(cb.like(cb.lower(locRoot.get("city")), pattern));
                tokenPredicates.add(cb.like(cb.lower(locRoot.get("state")), pattern));
            }
        }
        if (includeRemote) {
            tokenPredicates.add(cb.isTrue(locRoot.get("remote")));
        }

        Predicate anyToken = tokenPredicates.isEmpty()
                ? cb.disjunction()
                : cb.or(tokenPredicates.toArray(Predicate[]::new));
        sub.where(cb.and(
                cb.equal(locRoot.get("job").get("id"), root.get("id")),
                anyToken
        ));
        return cb.exists(sub);
    }

    private static EligibleJobResponse toEligibleResponse(
            Job job,
            List<JobLocationResponse> locations,
            List<RoleCategory> preferredRoles,
            List<PreferredLocation> preferredLocations,
            RemotePreference remotePreference,
            BigDecimal minExpectedSalary,
            String prefCurrency
    ) {
        List<String> matched = new ArrayList<>();
        List<String> unknown = new ArrayList<>();

        if (preferredRoles.isEmpty()) {
            unknown.add("USER_ROLE_PREFERENCE_UNSET");
        } else {
            matched.add("ROLE_CATEGORY");
        }

        if (preferredLocations.isEmpty()) {
            unknown.add("USER_LOCATION_PREFERENCE_UNSET");
        } else if (locations.isEmpty()) {
            unknown.add("LOCATION_UNSPECIFIED");
        } else {
            matched.add("LOCATION");
        }

        if (remotePreference != RemotePreference.ANY && job.getWorkMode() == WorkMode.UNSPECIFIED) {
            unknown.add("WORK_MODE_UNSPECIFIED");
        } else {
            matched.add("WORK_MODE");
        }

        if (job.getExperienceMinYears() == null && job.getExperienceMaxYears() == null) {
            unknown.add("EXPERIENCE_UNSPECIFIED");
        } else {
            matched.add("EXPERIENCE");
        }

        if (minExpectedSalary != null) {
            if (job.getSalaryMin() == null && job.getSalaryMax() == null) {
                unknown.add("SALARY_UNSPECIFIED");
            } else if (job.getSalaryCurrency() != null
                    && !job.getSalaryCurrency().trim().equalsIgnoreCase(prefCurrency)) {
                unknown.add("SALARY_CURRENCY_MISMATCH");
            } else {
                matched.add("SALARY");
            }
        }

        EligibilityStatus status = unknown.isEmpty()
                ? EligibilityStatus.CONFIRMED
                : EligibilityStatus.PARTIAL_UNKNOWN;

        return new EligibleJobResponse(
                job.getId(),
                job.getCompany().getId(),
                job.getCompany().getName(),
                job.getTitle(),
                job.getCanonicalUrl(),
                job.getRoleCategory(),
                job.getWorkMode(),
                job.getEmploymentType(),
                job.getStatus(),
                job.getPostedAt(),
                locations,
                job.getExperienceMinYears(),
                job.getExperienceMaxYears(),
                job.getSalaryMin(),
                job.getSalaryMax(),
                job.getSalaryCurrency(),
                status,
                List.copyOf(matched),
                List.copyOf(unknown)
        );
    }

    private static List<UUID> mergeIds(UUID single, Collection<UUID> many) {
        Set<UUID> merged = new LinkedHashSet<>();
        if (single != null) {
            merged.add(single);
        }
        if (many != null) {
            many.stream().filter(id -> id != null).forEach(merged::add);
        }
        return merged.isEmpty() ? null : List.copyOf(merged);
    }

    private static List<String> mergeStrings(String single, Collection<String> many) {
        Set<String> merged = new LinkedHashSet<>();
        if (single != null && !single.isBlank()) {
            merged.add(single.trim());
        }
        if (many != null) {
            many.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).forEach(merged::add);
        }
        return merged.isEmpty() ? null : List.copyOf(merged);
    }

    private Map<UUID, List<JobLocationResponse>> loadLocationsMap(List<Job> jobs) {
        if (jobs.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = jobs.stream().map(Job::getId).toList();
        return jobLocationRepository.findByJobIdIn(ids).stream()
                .collect(Collectors.groupingBy(
                        loc -> loc.getJob().getId(),
                        Collectors.mapping(JobQueryService::toLocationResponse, Collectors.toList())
                ));
    }

    public AdminJobResponse toAdminResponse(Job job, List<JobLocationResponse> locations) {
        return new AdminJobResponse(
                job.getId(),
                job.getCompany().getId(),
                job.getCompany().getName(),
                job.getTitle(),
                job.getNormalizedTitle(),
                job.getCanonicalUrl(),
                job.getRoleCategory(),
                job.getWorkMode(),
                job.getEmploymentType(),
                job.getStatus(),
                job.getDescription(),
                job.getPostedAt(),
                job.getFirstSeenAt(),
                job.getLastSeenAt(),
                job.getExpiredAt(),
                job.getRepostCount() == null ? 0 : job.getRepostCount(),
                job.getLastRepostedAt(),
                job.getDedupFingerprint(),
                locations
        );
    }

    private static PublicJobSummaryResponse toPublicSummary(Job job, List<JobLocationResponse> locations) {
        return new PublicJobSummaryResponse(
                job.getId(),
                job.getCompany().getId(),
                job.getCompany().getName(),
                job.getTitle(),
                job.getCanonicalUrl(),
                job.getRoleCategory(),
                job.getWorkMode(),
                job.getEmploymentType(),
                job.getStatus(),
                job.getPostedAt(),
                locations
        );
    }

    private static PublicJobDetailResponse toPublicDetail(Job job, List<JobLocationResponse> locations) {
        return new PublicJobDetailResponse(
                job.getId(),
                job.getCompany().getId(),
                job.getCompany().getName(),
                job.getTitle(),
                job.getCanonicalUrl(),
                job.getRoleCategory(),
                job.getWorkMode(),
                job.getEmploymentType(),
                job.getStatus(),
                job.getDescription(),
                job.getPostedAt(),
                locations
        );
    }

    private static JobLocationResponse toLocationResponse(JobLocation loc) {
        return new JobLocationResponse(
                loc.getCity(),
                loc.getState(),
                loc.getCountryCode(),
                loc.isRemote(),
                loc.getRawLocationText()
        );
    }

    private static JobObservationResponse toObservationResponse(JobSourceRecord r) {
        return new JobObservationResponse(
                r.getId(),
                r.getJob().getId(),
                r.getJobSource().getId(),
                r.getJobSource().getSourceCode(),
                r.getCollectionRun() != null ? r.getCollectionRun().getId() : null,
                r.getExternalJobId(),
                r.getOriginalUrl(),
                r.getNormalizedUrl(),
                r.getContentHash(),
                r.getProcessingStatus(),
                r.getProcessingErrorCategory(),
                r.getDedupDecision(),
                r.getDedupEvidence(),
                r.isActiveAtSource(),
                r.getCollectedAt(),
                r.getFirstSeenAt(),
                r.getLastSeenAt()
        );
    }
}
