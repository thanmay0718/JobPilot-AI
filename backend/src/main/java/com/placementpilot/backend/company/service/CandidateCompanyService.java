package com.placementpilot.backend.company.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.application.entity.ApplicationEvent;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import com.placementpilot.backend.application.repository.ApplicationEventRepository;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.application.repository.SavedJobRepository;
import com.placementpilot.backend.common.exception.ResourceNotFoundException;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyDetailResponse;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyDirectoryItem;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyDirectoryResponse;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyDirectorySummary;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyFilterOptionsResponse;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyHistoryApplicationItem;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyHistoryResponse;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanyInsightsResponse;
import com.placementpilot.backend.company.dto.CandidateCompanyDtos.CompanySkillItem;
import com.placementpilot.backend.company.entity.CareersVerificationStatus;
import com.placementpilot.backend.company.entity.Company;
import com.placementpilot.backend.company.entity.CompanyIndustry;
import com.placementpilot.backend.company.entity.CompanySizeCategory;
import com.placementpilot.backend.company.entity.CompanyVerificationStatus;
import com.placementpilot.backend.company.repository.CompanyRepository;
import com.placementpilot.backend.job.collection.normalization.LocationNormalizer;
import com.placementpilot.backend.job.entity.Job;
import com.placementpilot.backend.job.entity.JobEmploymentType;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.entity.JobStatus;
import com.placementpilot.backend.job.entity.WorkMode;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.job.repository.JobRepository;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchDetailsPayload;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Strictly read-only, authenticated candidate Company Intelligence service.
 * Exposes only active, VERIFIED companies and uses only non-stale current match evidence.
 * Never fabricates company ratings, reviews, headcount, compensation, or logos.
 */
@Service
public class CandidateCompanyService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int IN_CLAUSE_BATCH_SIZE = 200;

    private static final Set<ApplicationStatus> TERMINAL_STATUSES = Set.of(
            ApplicationStatus.OFFER_ACCEPTED,
            ApplicationStatus.OFFER_DECLINED,
            ApplicationStatus.REJECTED,
            ApplicationStatus.WITHDRAWN
    );

    private static final Set<ApplicationStatus> OFFER_STATUSES = Set.of(
            ApplicationStatus.OFFER,
            ApplicationStatus.OFFER_ACCEPTED,
            ApplicationStatus.OFFER_DECLINED
    );

    private final CompanyRepository companyRepository;
    private final JobRepository jobRepository;
    private final JobLocationRepository jobLocationRepository;
    private final JobMatchRepository jobMatchRepository;
    private final MatchExplanationRepository matchExplanationRepository;
    private final ApplicationRepository applicationRepository;
    private final ApplicationEventRepository applicationEventRepository;
    private final SavedJobRepository savedJobRepository;
    private final ObjectMapper objectMapper;
    private final NamedParameterJdbcTemplate directoryJdbc;

    public CandidateCompanyService(
            CompanyRepository companyRepository,
            JobRepository jobRepository,
            JobLocationRepository jobLocationRepository,
            JobMatchRepository jobMatchRepository,
            MatchExplanationRepository matchExplanationRepository,
            ApplicationRepository applicationRepository,
            ApplicationEventRepository applicationEventRepository,
            SavedJobRepository savedJobRepository,
            NamedParameterJdbcTemplate directoryJdbc,
            ObjectMapper objectMapper
    ) {
        this.companyRepository = companyRepository;
        this.jobRepository = jobRepository;
        this.jobLocationRepository = jobLocationRepository;
        this.jobMatchRepository = jobMatchRepository;
        this.matchExplanationRepository = matchExplanationRepository;
        this.applicationRepository = applicationRepository;
        this.applicationEventRepository = applicationEventRepository;
        this.savedJobRepository = savedJobRepository;
        this.objectMapper = objectMapper;
        this.directoryJdbc = directoryJdbc;
    }

    @Transactional(readOnly = true)
    public CompanyDirectoryResponse listCompanies(
            UUID userId,
            String q,
            String industryParam,
            String sizeCategoryParam,
            String location,
            String role,
            String workModeParam,
            String employmentTypeParam,
            boolean fresherOnly,
            boolean hasOpenings,
            boolean hasQualifiedMatches,
            boolean previouslyApplied,
            boolean hasSavedJobs,
            BigDecimal minMatchScore,
            String sortBy,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));

        // Keep global summary independent of page filters. Each EXISTS counts a company once.
        var params = new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("uid", userId);
        var summary = directoryJdbc.queryForObject("""
                SELECT count(*),
                  count(CASE WHEN EXISTS (SELECT 1 FROM jobs j WHERE j.company_id=c.id AND j.status='ACTIVE') THEN 1 END),
                  count(CASE WHEN EXISTS (SELECT 1 FROM jobs j JOIN job_matches m ON m.job_id=j.id
                    WHERE j.company_id=c.id AND j.status='ACTIVE' AND m.user_id=:uid
                    AND m.is_latest AND NOT m.is_stale AND m.qualification_status='QUALIFIED') THEN 1 END),
                  count(CASE WHEN EXISTS (SELECT 1 FROM applications a JOIN jobs j ON j.id=a.job_id
                    WHERE j.company_id=c.id AND a.user_id=:uid AND a.applied_at IS NOT NULL) THEN 1 END)
                FROM companies c WHERE c.is_active AND c.verification_status='VERIFIED'
                """, params, (rs, row) -> new CompanyDirectorySummary(
                        rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)));

        List<String> predicates = new ArrayList<>();
        predicates.add("c.is_active AND c.verification_status='VERIFIED'");
        if (cleanLower(q) != null) {
            predicates.add("position(:search in lower(c.name)) > 0");
            params.addValue("search", cleanLower(q));
        }
        if (cleanUpper(industryParam) != null) {
            predicates.add("c.industry=:industry");
            params.addValue("industry", cleanUpper(industryParam));
        }
        if (cleanUpper(sizeCategoryParam) != null) {
            predicates.add("c.company_size_category=:category");
            params.addValue("category", cleanUpper(sizeCategoryParam));
        }
        if (previouslyApplied) predicates.add("ap.company_id IS NOT NULL");
        if (hasSavedJobs) predicates.add("sv.company_id IS NOT NULL");

        // All job predicates share one opening. EXISTS avoids multiplying jobs by locations.
        if (hasOpenings) predicates.add("j.id IS NOT NULL");
        if (cleanLower(role) != null) {
            predicates.add("(position(:role in lower(j.title)) > 0 OR position(:role in lower(j.role_category)) > 0)");
            params.addValue("role", cleanLower(role));
        }
        if (cleanUpper(workModeParam) != null) {
            predicates.add("j.work_mode=:mode");
            params.addValue("mode", cleanUpper(workModeParam));
        }
        if (cleanUpper(employmentTypeParam) != null) {
            predicates.add("j.employment_type=:employment");
            params.addValue("employment", cleanUpper(employmentTypeParam));
        }
        if (fresherOnly) predicates.add("j.id IS NOT NULL AND coalesce(j.experience_min_years,0)<=1");
        if (minMatchScore != null) {
            predicates.add("m.match_score>=:minimum");
            params.addValue("minimum", minMatchScore);
        }
        if (cleanLower(location) != null) {
            List<String> places = new ArrayList<>();
            for (String alias : LocationNormalizer.aliasesLower(location)) {
                String key = "place" + places.size();
                params.addValue(key, alias);
                places.add("position(:" + key + " in lower(l.city)) > 0 OR position(:" + key + " in lower(l.raw_location_text)) > 0");
            }
            if (!places.isEmpty()) predicates.add("EXISTS (SELECT 1 FROM job_locations l WHERE l.job_id=j.id AND ("
                    + String.join(" OR ", places) + "))");
        }
        String grouped = """
                FROM companies c
                LEFT JOIN jobs j ON j.company_id=c.id AND j.status='ACTIVE'
                LEFT JOIN (SELECT job_id, match_score, qualification_status,
                    row_number() OVER (PARTITION BY job_id ORDER BY generated_at DESC, id) AS rn
                    FROM job_matches WHERE user_id=:uid AND is_latest AND NOT is_stale) m
                    ON m.job_id=j.id AND m.rn=1
                LEFT JOIN (SELECT DISTINCT aj.company_id FROM applications a JOIN jobs aj ON aj.id=a.job_id
                    WHERE a.user_id=:uid AND a.applied_at IS NOT NULL) ap ON ap.company_id=c.id
                LEFT JOIN (SELECT sj.company_id, count(*) AS num_saved FROM saved_jobs s JOIN jobs sj ON sj.id=s.job_id
                    WHERE s.user_id=:uid GROUP BY sj.company_id) sv ON sv.company_id=c.id
                WHERE
                """ + String.join(" AND ", predicates) +
                " GROUP BY c.id,c.name,ap.company_id,sv.num_saved" +
                (hasQualifiedMatches ? " HAVING count(CASE WHEN m.qualification_status='QUALIFIED' THEN 1 END)>0" : "");
        long totalElements = directoryJdbc.queryForObject(
                "SELECT count(*) FROM (SELECT c.id " + grouped + ") filtered", params, Long.class);
        String order = switch (sortBy == null ? "" : sortBy.trim().toLowerCase(Locale.ROOT)) {
            case "best_match" -> "best DESC NULLS LAST";
            case "openings" -> "openings DESC";
            case "recent" -> "recent DESC NULLS LAST";
            case "name_asc" -> "lower(c.name)";
            case "name_desc" -> "lower(c.name) DESC";
            default -> "qualified DESC,best DESC NULLS LAST,openings DESC";
        };
        params.addValue("limitRows", safeSize).addValue("skipRows", (long) safePage * safeSize);
        record Row(UUID id, long openings, long qualified, long analyzed, BigDecimal best,
                   boolean applied, long saved, List<String> tags, Instant recent) {}
        List<Row> rows = directoryJdbc.query("""
                SELECT c.id, count(j.id) AS openings,
                    count(CASE WHEN m.qualification_status='QUALIFIED' THEN 1 END) AS qualified,
                    count(m.job_id) AS analyzed, max(m.match_score) AS best,
                    ap.company_id IS NOT NULL AS applied, coalesce(sv.num_saved,0) AS saved,
                    string_agg(DISTINCT j.role_category, ',') AS tags,
                    max(coalesce(j.posted_at,j.first_seen_at)) AS recent
                """ + grouped + " ORDER BY " + order + ",lower(c.name),c.id LIMIT :limitRows OFFSET :skipRows",
                params, (rs, index) -> {
                    var recent = rs.getTimestamp("recent");
                    String tags = rs.getString("tags");
                    return new Row(rs.getObject("id", UUID.class), rs.getLong("openings"), rs.getLong("qualified"),
                            rs.getLong("analyzed"), rs.getBigDecimal("best"), rs.getBoolean("applied"), rs.getLong("saved"),
                            tags == null ? List.of() : java.util.Arrays.stream(tags.split(","))
                                    .map(CandidateCompanyService::humanizeEnum).sorted().toList(),
                            recent == null ? null : recent.toInstant());
                });
        Map<UUID, Company> byId = new HashMap<>();
        companyRepository.findAllById(rows.stream().map(Row::id).toList()).forEach(c -> byId.put(c.getId(), c));
        List<CompanyDirectoryItem> items = new ArrayList<>();
        for (Row row : rows) {
            Company c = byId.get(row.id());
            if (c == null || !c.isActive() || c.getVerificationStatus() != CompanyVerificationStatus.VERIFIED) continue;
            items.add(new CompanyDirectoryItem(c.getId(), c.getSlug(), c.getName(), c.getIndustry().name(),
                    c.getHeadquartersLocation(), c.getCountryCode(), c.getCompanySizeCategory().name(),
                    c.getVerificationStatus().name(), c.getCareersVerificationStatus().name(),
                    resolveSafeOfficialWebsite(c), resolveVerifiedCareersUrl(c), row.openings(), row.qualified(),
                    row.analyzed(), row.best(), row.applied(), row.saved(), row.tags(),
                    buildRecommendationReasons(row.openings(), row.qualified(), row.best(), location), row.recent()));
        }
        int totalPages = (int) Math.ceil((double) totalElements / safeSize);
        return new CompanyDirectoryResponse(summary, items, safePage, safeSize, totalElements, totalPages,
                safePage == 0, totalPages == 0 || safePage >= totalPages - 1, items.isEmpty());
    }

    @Transactional(readOnly = true)
    public CompanyDetailResponse getCompanyDetail(UUID userId, UUID companyId) {
        Company c = getVerifiedActiveCompanyOrThrow(companyId);

        List<Job> activeJobs = jobRepository.findByCompanyIdAndStatus(companyId, JobStatus.ACTIVE);

        List<UUID> jobIds = activeJobs.stream().map(Job::getId).toList();
        Set<String> locations = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (int i = 0; i < jobIds.size(); i += IN_CLAUSE_BATCH_SIZE) {
            List<UUID> chunk = jobIds.subList(i, Math.min(jobIds.size(), i + IN_CLAUSE_BATCH_SIZE));
            for (JobLocation loc : jobLocationRepository.findByJobIdIn(chunk)) {
                String label = loc.getCity() != null && !loc.getCity().isBlank() ? loc.getCity() : loc.getRawLocationText();
                if (label != null && !label.isBlank()) locations.add(LocationNormalizer.canonicalCity(label));
            }
        }

        Map<UUID, JobMatch> matchByJob = getEligibleMatchesByJobForCompany(userId, companyId);
        long analyzed = 0;
        long qualified = 0;
        long below = 0;
        BigDecimal best = null;
        List<BigDecimal> scores = new ArrayList<>();
        Set<String> roleTags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

        for (Job j : activeJobs) {
            if (j.getRoleCategory() != null) roleTags.add(humanizeEnum(j.getRoleCategory().name()));
            JobMatch m = matchByJob.get(j.getId());
            if (m != null) {
                analyzed++;
                if (m.getQualificationStatus() == MatchQualificationStatus.QUALIFIED) qualified++;
                else if (m.getQualificationStatus() == MatchQualificationStatus.BELOW_THRESHOLD) below++;
                if (m.getMatchScore() != null) {
                    scores.add(m.getMatchScore());
                    if (best == null || m.getMatchScore().compareTo(best) > 0) best = m.getMatchScore();
                }
            }
        }

        long savedCount = savedJobRepository.countByUserIdAndJobCompanyId(userId, companyId);
        long submittedCount = applicationRepository.countByUserIdAndJobCompanyIdAndAppliedAtIsNotNull(userId, companyId);

        return new CompanyDetailResponse(
                c.getId(),
                c.getSlug(),
                c.getName(),
                c.getIndustry() != null ? c.getIndustry().name() : null,
                c.getDescription(),
                c.getHeadquartersLocation(),
                c.getCountryCode(),
                c.getCompanySizeCategory() != null ? c.getCompanySizeCategory().name() : null,
                c.getVerificationStatus().name(),
                c.getLastVerifiedAt(),
                resolveSafeOfficialWebsite(c),
                resolveVerifiedCareersUrl(c),
                c.getCareersVerificationStatus().name(),
                activeJobs.size(),
                analyzed,
                qualified,
                below,
                best != null ? best.setScale(2, RoundingMode.HALF_UP) : null,
                average(scores),
                savedCount,
                submittedCount,
                submittedCount > 0,
                new ArrayList<>(roleTags),
                new ArrayList<>(locations),
                buildRecommendationReasons(activeJobs.size(), qualified, best, null)
        );
    }

    @Transactional(readOnly = true)
    public CompanyInsightsResponse getCompanyInsights(UUID userId, UUID companyId) {
        Company c = getVerifiedActiveCompanyOrThrow(companyId);
        long activeCount = jobRepository.countByCompanyIdAndStatus(companyId, JobStatus.ACTIVE);

        Map<UUID, JobMatch> matchByJob = getEligibleMatchesByJobForCompany(userId, companyId);
        long qualified = 0;
        long below = 0;
        BigDecimal best = null;
        List<BigDecimal> scores = new ArrayList<>();

        List<UUID> matchIds = new ArrayList<>();
        for (JobMatch m : matchByJob.values()) {
            matchIds.add(m.getId());
            if (m.getQualificationStatus() == MatchQualificationStatus.QUALIFIED) qualified++;
            else if (m.getQualificationStatus() == MatchQualificationStatus.BELOW_THRESHOLD) below++;
            if (m.getMatchScore() != null) {
                scores.add(m.getMatchScore());
                if (best == null || m.getMatchScore().compareTo(best) > 0) best = m.getMatchScore();
            }
        }

        Map<UUID, MatchExplanation> exByMatch = new HashMap<>();
        for (int i = 0; i < matchIds.size(); i += IN_CLAUSE_BATCH_SIZE) {
            List<UUID> chunk = matchIds.subList(i, Math.min(matchIds.size(), i + IN_CLAUSE_BATCH_SIZE));
            for (MatchExplanation me : matchExplanationRepository.findByJobMatchIdIn(chunk)) {
                exByMatch.put(me.getJobMatch().getId(), me);
            }
        }

        Map<String, SkillAgg> skillMap = new LinkedHashMap<>();

        for (JobMatch m : matchByJob.values()) {
            MatchExplanation ex = exByMatch.get(m.getId());
            if (ex == null || ex.getDetailsJson() == null || ex.getDetailsJson().isBlank()) continue;
            MatchDetailsPayload details;
            try {
                details = objectMapper.readValue(ex.getDetailsJson(), MatchDetailsPayload.class);
            } catch (Exception e) {
                continue;
            }
            if (details == null || details.skills() == null) continue;
            UUID jobId = m.getJob().getId();

            recordCompanySkills(skillMap, details.skills().matchedRequired(), jobId, true, true);
            recordCompanySkills(skillMap, details.skills().missingRequired(), jobId, false, true);
            recordCompanySkills(skillMap, details.skills().matchedPreferred(), jobId, true, false);
            recordCompanySkills(skillMap, details.skills().missingPreferred(), jobId, false, false);
        }

        List<CompanySkillItem> all = skillMap.entrySet().stream()
                .map(e -> new CompanySkillItem(
                        e.getKey(),
                        e.getValue().name,
                        e.getValue().req.size(),
                        e.getValue().pref.size(),
                        e.getValue().matched.size(),
                        e.getValue().missingReq.size(),
                        new ArrayList<>(e.getValue().jobs)
                ))
                .toList();

        List<CompanySkillItem> reqList = all.stream()
                .filter(i -> i.requiredInJobs() > 0)
                .sorted(Comparator.comparingLong(CompanySkillItem::requiredInJobs).reversed().thenComparing(CompanySkillItem::skillName))
                .limit(12)
                .toList();
        List<CompanySkillItem> prefList = all.stream()
                .filter(i -> i.preferredInJobs() > 0)
                .sorted(Comparator.comparingLong(CompanySkillItem::preferredInJobs).reversed().thenComparing(CompanySkillItem::skillName))
                .limit(10)
                .toList();
        List<CompanySkillItem> missingList = all.stream()
                .filter(i -> i.missingRequiredInJobs() > 0)
                .sorted(Comparator.comparingLong(CompanySkillItem::missingRequiredInJobs).reversed().thenComparing(CompanySkillItem::skillName))
                .limit(10)
                .toList();

        return new CompanyInsightsResponse(
                c.getId(),
                c.getName(),
                activeCount,
                matchByJob.size(),
                qualified,
                below,
                best != null ? best.setScale(2, RoundingMode.HALF_UP) : null,
                average(scores),
                reqList,
                prefList,
                missingList,
                "Derived strictly from your latest non-stale active job match explanations for this company. Missing evidence reflects what was not detected in your matched resume/profile, not necessarily a missing skill."
        );
    }

    @Transactional(readOnly = true)
    public CompanyHistoryResponse getCompanyHistory(UUID userId, UUID companyId) {
        Company c = getVerifiedActiveCompanyOrThrow(companyId);

        List<Application> apps = applicationRepository.findByUserIdAndJobCompanyId(userId, companyId).stream()
                .sorted(Comparator.comparing(
                        (Application a) -> a.getAppliedAt() != null ? a.getAppliedAt() : a.getCreatedAt(),
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        List<ApplicationEvent> events = applicationEventRepository.findAllByUserIdOrderByOccurredAtAsc(userId);
        Map<UUID, Set<ApplicationStatus>> reached = new HashMap<>();
        for (ApplicationEvent ev : events) {
            if (ev.getToStatus() != null) {
                reached.computeIfAbsent(ev.getApplication().getId(), k -> EnumSet.noneOf(ApplicationStatus.class))
                        .add(ev.getToStatus());
            }
        }

        long submitted = 0;
        long active = 0;
        long interviews = 0;
        long offers = 0;
        long rejections = 0;
        long withdrawals = 0;
        Instant lastActivity = null;

        List<CompanyHistoryApplicationItem> items = new ArrayList<>();
        for (Application a : apps) {
            if (a.getAppliedAt() != null) submitted++;
            if (!TERMINAL_STATUSES.contains(a.getStatus())) active++;
            Set<ApplicationStatus> r = reached.getOrDefault(a.getId(), Set.of());
            if (a.getAppliedAt() != null && r.contains(ApplicationStatus.INTERVIEW)) interviews++;
            if (a.getAppliedAt() != null && OFFER_STATUSES.stream().anyMatch(r::contains)) offers++;
            if (a.getStatus() == ApplicationStatus.REJECTED) rejections++;
            if (a.getStatus() == ApplicationStatus.WITHDRAWN) withdrawals++;
            Instant t = a.getUpdatedAt() != null ? a.getUpdatedAt() : a.getAppliedAt();
            if (t != null && (lastActivity == null || t.isAfter(lastActivity))) lastActivity = t;

            items.add(new CompanyHistoryApplicationItem(
                    a.getId(),
                    a.getJob().getId(),
                    a.getSnapshotJobTitle() != null ? a.getSnapshotJobTitle() : a.getJob().getTitle(),
                    a.getStatus().name(),
                    a.getAppliedAt(),
                    a.getUpdatedAt(),
                    a.getSnapshotMatchScore(),
                    a.getSnapshotResumeName(),
                    a.getFollowUpDate() != null ? a.getFollowUpDate().toString() : null
            ));
        }

        long savedCount = savedJobRepository.countByUserIdAndJobCompanyId(userId, companyId);

        return new CompanyHistoryResponse(
                c.getId(),
                c.getName(),
                submitted,
                savedCount,
                active,
                interviews,
                offers,
                rejections,
                withdrawals,
                lastActivity,
                items,
                "Strictly your personal application history with this company (ADR-026 explicit milestones). Does not represent company-wide hiring or acceptance rates."
        );
    }

    @Transactional(readOnly = true)
    public CompanyFilterOptionsResponse getFilterOptions() {
        List<Company> verified = companyRepository
                .findByVerificationStatusAndActiveTrue(CompanyVerificationStatus.VERIFIED, Pageable.unpaged())
                .getContent();
        Set<String> hqs = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Company c : verified) {
            if (c.getHeadquartersLocation() != null && !c.getHeadquartersLocation().isBlank()) {
                hqs.add(c.getHeadquartersLocation());
            }
        }
        return new CompanyFilterOptionsResponse(
                java.util.Arrays.stream(CompanyIndustry.values()).map(Enum::name).toList(),
                java.util.Arrays.stream(CompanySizeCategory.values()).map(Enum::name).toList(),
                new ArrayList<>(hqs),
                java.util.Arrays.stream(JobEmploymentType.values()).map(Enum::name).toList(),
                java.util.Arrays.stream(WorkMode.values()).map(Enum::name).toList()
        );
    }

    private Company getVerifiedActiveCompanyOrThrow(UUID companyId) {
        return companyRepository.findById(companyId)
                .filter(c -> c.isActive() && c.getVerificationStatus() == CompanyVerificationStatus.VERIFIED)
                .orElseThrow(() -> new ResourceNotFoundException("Company not found."));
    }

    /**
     * Strictly returns careersUrl ONLY when explicitly VERIFIED with a safe http/https URL
     * free of embedded credentials. Unverified, redirected, pending, blocked, or unavailable
     * URLs are never exposed as clickable careers links.
     */
    static String resolveVerifiedCareersUrl(Company c) {
        if (c == null || c.getCareersVerificationStatus() != CareersVerificationStatus.VERIFIED) {
            return null;
        }
        return sanitizeExternalUrl(c.getCareersUrl());
    }

    static String resolveSafeOfficialWebsite(Company c) {
        return c == null ? null : sanitizeExternalUrl(c.getOfficialWebsite());
    }

    static String sanitizeExternalUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            java.net.URI uri = java.net.URI.create(raw.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("https") && !scheme.equalsIgnoreCase("http"))) {
                return null;
            }
            if (uri.getHost() == null || uri.getHost().isBlank() || uri.getUserInfo() != null) {
                return null;
            }
            return uri.toString();
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private Map<UUID, JobMatch> getEligibleMatchesByJobForCompany(UUID userId, UUID companyId) {
        Map<UUID, JobMatch> map = new LinkedHashMap<>();
        for (JobMatch m : jobMatchRepository.findAllCurrentEligibleWithJobAndCompanyByUserId(userId)) {
            if (m.getJob() != null && m.getJob().getCompany() != null && companyId.equals(m.getJob().getCompany().getId())) {
                map.putIfAbsent(m.getJob().getId(), m);
            }
        }
        return map;
    }

    private static List<String> buildRecommendationReasons(long openings, long qualified, BigDecimal bestScore, String location) {
        List<String> out = new ArrayList<>();
        if (openings > 0) {
            out.add(openings + " active opening" + (openings == 1 ? "" : "s")
                    + (location != null && !location.isBlank() ? " matching " + location.trim() : "") + ".");
        }
        if (qualified > 0) {
            out.add(qualified + " qualified match" + (qualified == 1 ? "" : "es") + " for your profile.");
        }
        if (bestScore != null) {
            out.add("Highest current match: " + bestScore.setScale(0, RoundingMode.HALF_UP) + "%.");
        }
        return out;
    }

    private static BigDecimal average(List<BigDecimal> values) {
        if (values == null || values.isEmpty()) return null;
        BigDecimal sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(values.size()), 2, RoundingMode.HALF_UP);
    }

    private static String cleanLower(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private static String cleanUpper(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static String humanizeEnum(String raw) {
        String[] parts = raw.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(p.charAt(0)).append(p.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static final class SkillAgg {
        String name;
        final Set<UUID> req = new LinkedHashSet<>();
        final Set<UUID> pref = new LinkedHashSet<>();
        final Set<UUID> matched = new LinkedHashSet<>();
        final Set<UUID> missingReq = new LinkedHashSet<>();
        final Set<UUID> jobs = new LinkedHashSet<>();
    }

    private static void recordCompanySkills(
            Map<String, SkillAgg> map,
            List<String> skills,
            UUID jobId,
            boolean isMatched,
            boolean isRequired
    ) {
        if (skills == null) return;
        for (String raw : skills) {
            if (raw == null || raw.isBlank()) continue;
            String cleaned = raw.trim();
            String key = cleaned.toLowerCase(Locale.ROOT);
            SkillAgg agg = map.computeIfAbsent(key, k -> new SkillAgg());
            if (agg.name == null) agg.name = cleaned;
            agg.jobs.add(jobId);
            if (isRequired) agg.req.add(jobId);
            else agg.pref.add(jobId);
            if (isMatched) agg.matched.add(jobId);
            else if (isRequired) agg.missingReq.add(jobId);
        }
    }
}
