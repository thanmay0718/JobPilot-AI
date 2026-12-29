package com.placementpilot.backend.analytics.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.AppliedFilterMeta;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.ApplicationPerformanceResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.CalendarDay;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.CareerInsightsResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.CompanyApplicationItem;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.CompanyInsightsResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.CompanyPerformanceItem;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.FeedbackSummary;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.FilterOptions;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.InsightItem;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.InterviewPerformanceResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.KpiMetric;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.MilestoneCount;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.OutcomeSummary;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.OverviewResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.ResumeFilterOption;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.ResumePerformanceItem;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.ResumePerformanceResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.RoundTypeBreakdown;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.SkillDemandItem;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.SkillIntelligenceResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.SkillPriorityItem;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.StatusCount;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.TimelineBucket;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.TrendPoint;
import com.placementpilot.backend.application.entity.Application;
import com.placementpilot.backend.application.entity.ApplicationEvent;
import com.placementpilot.backend.application.entity.ApplicationInterviewRound;
import com.placementpilot.backend.application.entity.InterviewRoundStatus;
import com.placementpilot.backend.application.entity.InterviewRoundType;
import com.placementpilot.backend.application.repository.ApplicationEventRepository;
import com.placementpilot.backend.application.repository.ApplicationInterviewRoundRepository;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.application.repository.SavedJobRepository;
import com.placementpilot.backend.common.exception.BusinessValidationException;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.job.collection.normalization.LocationNormalizer;
import com.placementpilot.backend.job.entity.JobLocation;
import com.placementpilot.backend.job.repository.JobLocationRepository;
import com.placementpilot.backend.matching.dto.MatchDtos.MatchDetailsPayload;
import com.placementpilot.backend.matching.entity.JobMatch;
import com.placementpilot.backend.matching.entity.MatchExplanation;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.matching.repository.MatchExplanationRepository;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import com.placementpilot.backend.profile.entity.Resume;
import com.placementpilot.backend.profile.repository.ResumeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Computes strictly user-scoped, evidence-based Career Analytics across applications,
 * interviews, resume versions, skills, companies, and personalized insights.
 * Preserves ADR-026 analytics definitions (explicit-only milestones, zero stage inference,
 * undecided offers excluded from acceptance rate, valid 0% match scores preserved).
 */
@Service
public class CareerAnalyticsService {

    private static final Logger log = LoggerFactory.getLogger(CareerAnalyticsService.class);

    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("d MMM");
    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MMM yyyy");
    private static final int LOW_SAMPLE_THRESHOLD = 5;
    private static final int MAX_COMPANY_PAGE_SIZE = 100;
    private static final int IN_CLAUSE_BATCH_SIZE = 200;

    private static final Set<InterviewRoundType> ASSESSMENT_TYPES = Set.of(
            InterviewRoundType.ONLINE_ASSESSMENT,
            InterviewRoundType.CODING_ASSESSMENT,
            InterviewRoundType.APTITUDE_ASSESSMENT
    );

    private static final Set<InterviewRoundStatus> COMPLETED_ROUND_STATUSES = Set.of(
            InterviewRoundStatus.COMPLETED,
            InterviewRoundStatus.PASSED,
            InterviewRoundStatus.FAILED,
            InterviewRoundStatus.RESULT_PENDING
    );

    private static final Set<ApplicationStatus> TERMINAL_STATUSES = Set.of(
            ApplicationStatus.OFFER_ACCEPTED,
            ApplicationStatus.OFFER_DECLINED,
            ApplicationStatus.REJECTED,
            ApplicationStatus.WITHDRAWN
    );

    private static final Set<ApplicationStatus> OFFER_MILESTONE_STATUSES = Set.of(
            ApplicationStatus.OFFER,
            ApplicationStatus.OFFER_ACCEPTED,
            ApplicationStatus.OFFER_DECLINED
    );

    private static final Map<String, String> SKILL_ALIASES = buildSkillAliases();

    private final ApplicationRepository applicationRepository;
    private final ApplicationEventRepository eventRepository;
    private final ApplicationInterviewRoundRepository interviewRoundRepository;
    private final SavedJobRepository savedJobRepository;
    private final ResumeRepository resumeRepository;
    private final JobLocationRepository jobLocationRepository;
    private final JobMatchRepository jobMatchRepository;
    private final MatchExplanationRepository matchExplanationRepository;
    private final NotificationPreferenceRepository notificationPreferenceRepository;
    private final ObjectMapper objectMapper;

    public CareerAnalyticsService(
            ApplicationRepository applicationRepository,
            ApplicationEventRepository eventRepository,
            ApplicationInterviewRoundRepository interviewRoundRepository,
            SavedJobRepository savedJobRepository,
            ResumeRepository resumeRepository,
            JobLocationRepository jobLocationRepository,
            JobMatchRepository jobMatchRepository,
            MatchExplanationRepository matchExplanationRepository,
            NotificationPreferenceRepository notificationPreferenceRepository,
            ObjectMapper objectMapper
    ) {
        this.applicationRepository = applicationRepository;
        this.eventRepository = eventRepository;
        this.interviewRoundRepository = interviewRoundRepository;
        this.savedJobRepository = savedJobRepository;
        this.resumeRepository = resumeRepository;
        this.jobLocationRepository = jobLocationRepository;
        this.jobMatchRepository = jobMatchRepository;
        this.matchExplanationRepository = matchExplanationRepository;
        this.notificationPreferenceRepository = notificationPreferenceRepository;
        this.objectMapper = objectMapper;
    }

    public ZoneId resolveUserZone(UUID userId) {
        return notificationPreferenceRepository.findByUserId(userId)
                .map(NotificationPreference::resolveZoneId)
                .orElse(ZoneId.of(NotificationPreference.DEFAULT_TIMEZONE));
    }

    @Transactional(readOnly = true)
    public OverviewResponse getOverview(UUID userId, CareerAnalyticsFilter filter) {
        Instant now = Instant.now();
        LocalDate today = LocalDate.now(filter.zone());
        long totalSaved = savedJobRepository.countByUserId(userId);

        List<Application> allApps = applicationRepository.findByUserId(userId);
        List<Application> scopedApps = applyAttributeFilters(allApps, filter);
        Map<UUID, Set<ApplicationStatus>> reachedMap = buildReachedStatusesMap(userId);
        List<Resume> allResumes = resumeRepository.findByUserIdOrderByUploadedAtDesc(userId);
        List<ApplicationInterviewRound> allRounds = interviewRoundRepository.findByApplicationUserIdOrderByScheduledAtAsc(userId);

        List<Application> submittedAllTime = scopedApps.stream().filter(a -> a.getAppliedAt() != null).toList();
        List<Application> submittedCurrent = submittedAllTime.stream()
                .filter(a -> filter.inCurrentPeriod(a.getAppliedAt()))
                .toList();
        List<Application> submittedPrevious = submittedAllTime.stream()
                .filter(a -> filter.inPreviousPeriod(a.getAppliedAt()))
                .toList();

        long curSubmitted = submittedCurrent.size();
        long prevSubmitted = submittedPrevious.size();

        long curShortlisted = countWithMilestone(submittedCurrent, reachedMap, Set.of(ApplicationStatus.SHORTLISTED));
        long prevShortlisted = countWithMilestone(submittedPrevious, reachedMap, Set.of(ApplicationStatus.SHORTLISTED));

        long curInterviewed = countWithMilestone(submittedCurrent, reachedMap, Set.of(ApplicationStatus.INTERVIEW));
        long prevInterviewed = countWithMilestone(submittedPrevious, reachedMap, Set.of(ApplicationStatus.INTERVIEW));

        long curOffered = countWithMilestone(submittedCurrent, reachedMap, OFFER_MILESTONE_STATUSES);
        long prevOffered = countWithMilestone(submittedPrevious, reachedMap, OFFER_MILESTONE_STATUSES);

        BigDecimal curInterviewRate = percent(curInterviewed, curSubmitted);
        BigDecimal prevInterviewRate = percent(prevInterviewed, prevSubmitted);

        BigDecimal curOfferRate = percent(curOffered, curSubmitted);
        BigDecimal prevOfferRate = percent(prevOffered, prevSubmitted);

        BigDecimal curAvgScore = averageSnapshotScore(submittedCurrent);
        BigDecimal prevAvgScore = averageSnapshotScore(submittedPrevious);

        long offersAccepted = submittedAllTime.stream().filter(a -> a.getStatus() == ApplicationStatus.OFFER_ACCEPTED).count();
        long offersDeclined = submittedAllTime.stream().filter(a -> a.getStatus() == ApplicationStatus.OFFER_DECLINED).count();
        long undecidedOffers = submittedAllTime.stream().filter(a -> a.getStatus() == ApplicationStatus.OFFER).count();

        long upcomingFollowUps = scopedApps.stream()
                .filter(a -> a.getFollowUpDate() != null
                        && !TERMINAL_STATUSES.contains(a.getStatus())
                        && !a.getFollowUpDate().isBefore(today))
                .count();
        long overdueFollowUps = scopedApps.stream()
                .filter(a -> a.getFollowUpDate() != null
                        && !TERMINAL_STATUSES.contains(a.getStatus())
                        && a.getFollowUpDate().isBefore(today))
                .count();

        Set<UUID> scopedAppIds = new HashSet<>();
        for (Application a : scopedApps) {
            scopedAppIds.add(a.getId());
        }

        long upcomingInterviews = allRounds.stream()
                .filter(r -> scopedAppIds.contains(r.getApplication().getId()))
                .filter(r -> r.getStatus() == InterviewRoundStatus.SCHEDULED || r.getStatus() == InterviewRoundStatus.RESCHEDULED)
                .filter(r -> r.getScheduledAt() != null && !r.getScheduledAt().isBefore(now))
                .count();

        long assessmentsPending = allRounds.stream()
                .filter(r -> scopedAppIds.contains(r.getApplication().getId()))
                .filter(r -> ASSESSMENT_TYPES.contains(r.getRoundType()))
                .filter(r -> r.getStatus() == InterviewRoundStatus.SCHEDULED || r.getStatus() == InterviewRoundStatus.RESCHEDULED)
                .filter(r -> r.getScheduledAt() != null && !r.getScheduledAt().isBefore(now))
                .count();

        List<TrendPoint> submittedTrend = buildCompactDailyTrend(submittedCurrent, filter);

        List<KpiMetric> kpis = List.of(
                countKpi("submitted", "Submitted Applications", curSubmitted, prevSubmitted,
                        filter.comparisonAvailable(), "SUBMITTED_IN_PERIOD",
                        "Distinct applications where applied_at falls inside the selected period.", submittedTrend),
                countKpi("shortlisted", "Shortlisted Applications", curShortlisted, prevShortlisted,
                        filter.comparisonAvailable(), "SUBMITTED_IN_PERIOD",
                        "Submitted applications in this period that explicitly recorded a SHORTLISTED event.", List.of()),
                countKpi("interviews", "Interviews Reached", curInterviewed, prevInterviewed,
                        filter.comparisonAvailable(), "SUBMITTED_IN_PERIOD",
                        "Submitted applications in this period that explicitly recorded an INTERVIEW event.", List.of()),
                countKpi("offers", "Offers Received", curOffered, prevOffered,
                        filter.comparisonAvailable(), "SUBMITTED_IN_PERIOD",
                        "Submitted applications in this period that explicitly reached OFFER, OFFER_ACCEPTED, or OFFER_DECLINED.", List.of()),
                rateKpi("interview_rate", "Application-to-Interview Rate",
                        curInterviewRate, prevInterviewRate,
                        curInterviewed, curSubmitted, prevSubmitted,
                        filter.comparisonAvailable(), "SUBMITTED_IN_PERIOD",
                        "Distinct submitted applications explicitly reaching INTERVIEW divided by submitted applications."),
                rateKpi("offer_rate", "Application-to-Offer Rate",
                        curOfferRate, prevOfferRate,
                        curOffered, curSubmitted, prevSubmitted,
                        filter.comparisonAvailable(), "SUBMITTED_IN_PERIOD",
                        "Distinct submitted applications reaching supported offer milestones divided by submitted applications."),
                scoreKpi("avg_match_score", "Average Recorded Match Score",
                        curAvgScore, prevAvgScore,
                        countScoreSamples(submittedCurrent), countScoreSamples(submittedPrevious),
                        filter.comparisonAvailable(),
                        "Average historical snapshot_match_score at submission. Excludes unknown scores and preserves valid 0% scores."),
                currentCountKpi("pending_followups", "Pending Follow-ups",
                        upcomingFollowUps + overdueFollowUps,
                        "Non-terminal applications with a scheduled follow-up date (" + overdueFollowUps + " overdue, " + upcomingFollowUps + " upcoming)."),
                currentCountKpi("upcoming_interviews", "Upcoming Interviews",
                        upcomingInterviews,
                        "Future scheduled or rescheduled interview/assessment rounds across matching applications.")
        );

        List<MilestoneCount> milestones = buildMilestones(submittedCurrent, reachedMap);
        List<InsightItem> topInsights = buildInsightsList(userId, filter, scopedApps, submittedCurrent, reachedMap, allResumes, allRounds, now, today);
        if (topInsights.size() > 4) {
            topInsights = topInsights.subList(0, 4);
        }

        return new OverviewResponse(
                toFilterMeta(filter),
                totalSaved,
                scopedApps.size(),
                curSubmitted,
                submittedAllTime.size(),
                upcomingFollowUps,
                overdueFollowUps,
                upcomingInterviews,
                assessmentsPending,
                offersAccepted,
                offersDeclined,
                undecidedOffers,
                percent(offersAccepted, offersAccepted + offersDeclined),
                kpis,
                milestones,
                topInsights,
                buildFilterOptions(allApps, allResumes)
        );
    }

    @Transactional(readOnly = true)
    public ApplicationPerformanceResponse getApplications(UUID userId, CareerAnalyticsFilter filter, String granularityParam) {
        String granularity = normalizeGranularity(granularityParam);
        List<Application> scopedApps = applyAttributeFilters(applicationRepository.findByUserId(userId), filter);
        Map<UUID, Set<ApplicationStatus>> reachedMap = buildReachedStatusesMap(userId);

        List<Application> submittedAllTime = scopedApps.stream().filter(a -> a.getAppliedAt() != null).toList();
        List<Application> submittedCurrent = submittedAllTime.stream()
                .filter(a -> filter.inCurrentPeriod(a.getAppliedAt()))
                .toList();
        List<Application> submittedPrevious = submittedAllTime.stream()
                .filter(a -> filter.inPreviousPeriod(a.getAppliedAt()))
                .toList();

        List<TimelineBucket> timeline = buildTimeline(submittedCurrent, submittedPrevious, filter, granularity);
        List<MilestoneCount> milestones = buildMilestones(submittedCurrent, reachedMap);

        Map<ApplicationStatus, Long> statusCounts = new EnumMap<>(ApplicationStatus.class);
        for (ApplicationStatus s : ApplicationStatus.values()) {
            statusCounts.put(s, 0L);
        }
        for (Application a : scopedApps) {
            statusCounts.merge(a.getStatus(), 1L, Long::sum);
        }
        List<StatusCount> statusDistribution = statusCounts.entrySet().stream()
                .map(e -> new StatusCount(e.getKey().name(), humanizeEnum(e.getKey().name()), e.getValue()))
                .toList();

        long rejected = submittedCurrent.stream().filter(a -> a.getStatus() == ApplicationStatus.REJECTED).count();
        long withdrawn = submittedCurrent.stream().filter(a -> a.getStatus() == ApplicationStatus.WITHDRAWN).count();
        long offerAccepted = submittedCurrent.stream().filter(a -> a.getStatus() == ApplicationStatus.OFFER_ACCEPTED).count();
        long offerDeclined = submittedCurrent.stream().filter(a -> a.getStatus() == ApplicationStatus.OFFER_DECLINED).count();
        long pendingActive = submittedCurrent.size() - rejected - withdrawn - offerAccepted - offerDeclined;

        List<CalendarDay> calendar = buildActivityCalendar(submittedAllTime, filter);

        return new ApplicationPerformanceResponse(
                toFilterMeta(filter),
                granularity,
                submittedCurrent.size(),
                submittedPrevious.size(),
                timeline,
                milestones,
                statusDistribution,
                new OutcomeSummary(rejected, withdrawn, offerAccepted, offerDeclined, Math.max(0, pendingActive), submittedCurrent.size()),
                calendar,
                "Milestones count distinct submitted applications (applied_at IS NOT NULL) with explicit application_events records. Skipped stages are never inferred. Status distribution reflects current state of filtered applications."
        );
    }

    @Transactional(readOnly = true)
    public InterviewPerformanceResponse getInterviews(UUID userId, CareerAnalyticsFilter filter) {
        Instant now = Instant.now();
        List<Application> scopedApps = applyAttributeFilters(applicationRepository.findByUserId(userId), filter);
        Set<UUID> scopedAppIds = new HashSet<>();
        Map<UUID, Application> appById = new HashMap<>();
        for (Application a : scopedApps) {
            scopedAppIds.add(a.getId());
            appById.put(a.getId(), a);
        }

        List<ApplicationInterviewRound> allRounds = interviewRoundRepository.findByApplicationUserIdOrderByScheduledAtAsc(userId);
        // Historical interview activity is strictly bounded to the selected period.
        // Future scheduled rounds NEVER inflate historical period counts.
        List<ApplicationInterviewRound> periodRounds = allRounds.stream()
                .filter(r -> scopedAppIds.contains(r.getApplication().getId()))
                .filter(r -> {
                    Instant ref = r.getScheduledAt() != null ? r.getScheduledAt() : r.getCreatedAt();
                    return filter.inCurrentPeriod(ref);
                })
                .toList();

        // Current upcoming schedule & past awaiting update are current-state populations across scoped applications.
        long upcoming = 0;
        long assessmentsPending = 0;
        long pastAwaitingUpdate = 0;
        for (ApplicationInterviewRound r : allRounds) {
            if (!scopedAppIds.contains(r.getApplication().getId())) continue;
            InterviewRoundStatus st = r.getStatus();
            if (st == InterviewRoundStatus.SCHEDULED || st == InterviewRoundStatus.RESCHEDULED) {
                if (r.getScheduledAt() != null && r.getScheduledAt().isBefore(now)) {
                    pastAwaitingUpdate++;
                } else if (r.getScheduledAt() != null && !r.getScheduledAt().isBefore(now)) {
                    upcoming++;
                    if (ASSESSMENT_TYPES.contains(r.getRoundType())) {
                        assessmentsPending++;
                    }
                }
            }
        }

        long totalRounds = periodRounds.size();
        long scheduledRounds = 0;
        long completedRounds = 0;
        long cancelledRounds = 0;
        long rescheduledRounds = 0;
        long assessmentsCompleted = 0;

        Map<InterviewRoundType, long[]> typeStats = new EnumMap<>(InterviewRoundType.class);
        for (InterviewRoundType t : InterviewRoundType.values()) {
            typeStats.put(t, new long[9]); // total, sched, comp, pass, fail, pending, cancel, resched, pastAwait
        }

        List<FeedbackSummary> feedbackSummaries = new ArrayList<>();

        for (ApplicationInterviewRound r : periodRounds) {
            InterviewRoundStatus st = r.getStatus();
            InterviewRoundType rt = r.getRoundType();
            long[] bucket = typeStats.get(rt);
            bucket[0]++;

            boolean isPastUnresolved = (st == InterviewRoundStatus.SCHEDULED || st == InterviewRoundStatus.RESCHEDULED)
                    && r.getScheduledAt() != null && r.getScheduledAt().isBefore(now);

            if (st == InterviewRoundStatus.SCHEDULED || st == InterviewRoundStatus.RESCHEDULED) {
                scheduledRounds++;
                bucket[1]++;
                if (st == InterviewRoundStatus.RESCHEDULED) {
                    rescheduledRounds++;
                    bucket[7]++;
                }
                if (isPastUnresolved) {
                    bucket[8]++;
                }
            } else if (COMPLETED_ROUND_STATUSES.contains(st)) {
                completedRounds++;
                bucket[2]++;
                if (st == InterviewRoundStatus.PASSED) bucket[3]++;
                else if (st == InterviewRoundStatus.FAILED) bucket[4]++;
                else if (st == InterviewRoundStatus.RESULT_PENDING) bucket[5]++;
                if (ASSESSMENT_TYPES.contains(rt)) {
                    assessmentsCompleted++;
                }
            } else if (st == InterviewRoundStatus.CANCELLED) {
                cancelledRounds++;
                bucket[6]++;
            }

            if (r.getFeedback() != null && !r.getFeedback().isBlank()) {
                Application app = appById.get(r.getApplication().getId());
                feedbackSummaries.add(new FeedbackSummary(
                        r.getId(),
                        r.getApplication().getId(),
                        resolveCompanyName(app),
                        resolveJobTitle(app),
                        rt.name(),
                        st.name(),
                        r.getResult(),
                        r.getCompletedAt(),
                        r.getFeedback().trim()
                ));
            }
        }

        List<RoundTypeBreakdown> byRoundType = typeStats.entrySet().stream()
                .map(e -> {
                    long[] b = e.getValue();
                    return new RoundTypeBreakdown(
                            e.getKey().name(),
                            humanizeEnum(e.getKey().name()),
                            b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7], b[8]
                    );
                })
                .toList();

        // Timing metrics from explicit submission -> first interview -> offer events
        List<ApplicationEvent> allEvents = eventRepository.findAllByUserIdOrderByOccurredAtAsc(userId);
        Map<UUID, Instant> firstInterviewAt = new HashMap<>();
        Map<UUID, Instant> firstOfferAt = new HashMap<>();
        for (ApplicationEvent ev : allEvents) {
            UUID appId = ev.getApplication().getId();
            if (!scopedAppIds.contains(appId)) continue;
            if (ev.getToStatus() == ApplicationStatus.INTERVIEW) {
                firstInterviewAt.putIfAbsent(appId, ev.getOccurredAt());
            }
            if (OFFER_MILESTONE_STATUSES.contains(ev.getToStatus())) {
                firstOfferAt.putIfAbsent(appId, ev.getOccurredAt());
            }
        }

        List<Double> daysToInterview = new ArrayList<>();
        List<Double> daysInterviewToOffer = new ArrayList<>();
        for (Application a : scopedApps) {
            if (a.getAppliedAt() == null || !filter.inCurrentPeriod(a.getAppliedAt())) continue;
            Instant fi = firstInterviewAt.get(a.getId());
            if (fi != null && !fi.isBefore(a.getAppliedAt())) {
                daysToInterview.add(Duration.between(a.getAppliedAt(), fi).toHours() / 24.0);
                Instant fo = firstOfferAt.get(a.getId());
                if (fo != null && !fo.isBefore(fi)) {
                    daysInterviewToOffer.add(Duration.between(fi, fo).toHours() / 24.0);
                }
            }
        }

        feedbackSummaries.sort(Comparator.comparing(
                FeedbackSummary::completedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        if (feedbackSummaries.size() > 15) {
            feedbackSummaries = feedbackSummaries.subList(0, 15);
        }

        return new InterviewPerformanceResponse(
                toFilterMeta(filter),
                totalRounds,
                scheduledRounds,
                completedRounds,
                cancelledRounds,
                rescheduledRounds,
                upcoming,
                assessmentsPending,
                assessmentsCompleted,
                pastAwaitingUpdate,
                median(daysToInterview),
                daysToInterview.size(),
                median(daysInterviewToOffer),
                daysInterviewToOffer.size(),
                byRoundType,
                feedbackSummaries,
                "Historical round counts (total, completed, cancelled, byRoundType) are strictly bounded to the selected period. Upcoming interviews, pending assessments, and past awaiting update reflect current active schedule state across matching applications. Completing a round does not imply passing."
        );
    }

    @Transactional(readOnly = true)
    public ResumePerformanceResponse getResumes(UUID userId, CareerAnalyticsFilter filter) {
        List<Resume> currentResumes = resumeRepository.findByUserIdOrderByUploadedAtDesc(userId);
        List<Application> scopedApps = applyAttributeFilters(applicationRepository.findByUserId(userId), filter);
        Map<UUID, Set<ApplicationStatus>> reachedMap = buildReachedStatusesMap(userId);
        return buildResumePerformance(filter, currentResumes, scopedApps, reachedMap);
    }

    private ResumePerformanceResponse buildResumePerformance(
            CareerAnalyticsFilter filter,
            List<Resume> currentResumes,
            List<Application> scopedApps,
            Map<UUID, Set<ApplicationStatus>> reachedMap
    ) {
        Map<UUID, Resume> resumeById = new HashMap<>();
        for (Resume r : currentResumes) {
            resumeById.put(r.getId(), r);
        }

        List<Application> submitted = scopedApps.stream()
                .filter(a -> a.getAppliedAt() != null && filter.inCurrentPeriod(a.getAppliedAt()))
                .toList();

        record GroupKey(String key, UUID resumeId, UUID collectionId, String displayName, Integer versionNumber,
                        boolean primary, boolean deleted, boolean unattributed) {
        }

        Map<String, GroupKey> metaMap = new LinkedHashMap<>();
        Map<String, List<Application>> appsByGroup = new LinkedHashMap<>();

        // Include existing owned resumes even with 0 submitted apps so candidate can see unused versions.
        for (Resume r : currentResumes) {
            String key = "resume:" + r.getId();
            metaMap.put(key, new GroupKey(
                    key, r.getId(),
                    r.getCollection() != null ? r.getCollection().getId() : null,
                    r.getDisplayName() != null && !r.getDisplayName().isBlank() ? r.getDisplayName() : r.getFileName(),
                    r.getVersionNumber(),
                    r.isPrimary(),
                    false,
                    false
            ));
            appsByGroup.put(key, new ArrayList<>());
        }

        long unattributedCount = 0;
        for (Application a : submitted) {
            String key;
            if (a.getResume() != null) {
                Resume r = resumeById.get(a.getResume().getId());
                if (r != null) {
                    key = "resume:" + r.getId();
                } else {
                    String name = (a.getSnapshotResumeName() != null && !a.getSnapshotResumeName().isBlank())
                            ? a.getSnapshotResumeName() : "Deleted resume";
                    key = "deleted:" + a.getResume().getId();
                    metaMap.putIfAbsent(key, new GroupKey(key, a.getResume().getId(), null, name, null, false, true, false));
                    appsByGroup.putIfAbsent(key, new ArrayList<>());
                }
            } else if (a.getSnapshotResumeName() != null && !a.getSnapshotResumeName().isBlank()) {
                String cleanName = a.getSnapshotResumeName().trim();
                key = "snapshot:" + cleanName.toLowerCase(Locale.ROOT);
                metaMap.putIfAbsent(key, new GroupKey(key, null, null, cleanName, null, false, true, false));
                appsByGroup.putIfAbsent(key, new ArrayList<>());
            } else {
                key = "unattributed";
                unattributedCount++;
                metaMap.putIfAbsent(key, new GroupKey(key, null, null, "Not recorded", null, false, false, true));
                appsByGroup.putIfAbsent(key, new ArrayList<>());
            }
            appsByGroup.get(key).add(a);
        }

        List<ResumePerformanceItem> items = new ArrayList<>();
        for (Map.Entry<String, GroupKey> entry : metaMap.entrySet()) {
            GroupKey gk = entry.getValue();
            List<Application> groupApps = appsByGroup.getOrDefault(entry.getKey(), List.of());
            long total = groupApps.size();
            long shortlists = countWithMilestone(groupApps, reachedMap, Set.of(ApplicationStatus.SHORTLISTED));
            long interviews = countWithMilestone(groupApps, reachedMap, Set.of(ApplicationStatus.INTERVIEW));
            long offers = countWithMilestone(groupApps, reachedMap, OFFER_MILESTONE_STATUSES);
            BigDecimal avgScore = averageSnapshotScore(groupApps);
            int scoreSamples = countScoreSamples(groupApps);

            boolean lowSample = total > 0 && total < LOW_SAMPLE_THRESHOLD;
            String warning = lowSample
                    ? "Only " + total + " application" + (total == 1 ? "" : "s") + " used this resume in the selected period. More application history is needed for a reliable comparison."
                    : null;

            items.add(new ResumePerformanceItem(
                    gk.key(),
                    gk.resumeId(),
                    gk.collectionId(),
                    gk.displayName(),
                    gk.versionNumber(),
                    gk.primary(),
                    gk.deleted(),
                    gk.unattributed(),
                    total,
                    shortlists,
                    interviews,
                    offers,
                    percent(interviews, total),
                    percent(offers, total),
                    avgScore,
                    scoreSamples,
                    lowSample,
                    warning
            ));
        }

        items.sort(Comparator
                .comparingLong(ResumePerformanceItem::applicationsSubmitted).reversed()
                .thenComparing(ResumePerformanceItem::primary, Comparator.reverseOrder())
                .thenComparing(ResumePerformanceItem::displayName, String.CASE_INSENSITIVE_ORDER));

        return new ResumePerformanceResponse(
                toFilterMeta(filter),
                items.size(),
                submitted.size(),
                unattributedCount,
                items,
                "Uses historical application resume attribution and snapshot match scores. Applications without recorded resume metadata are grouped under 'Not recorded' and never attributed to today's primary resume."
        );
    }

    @Transactional(readOnly = true)
    public SkillIntelligenceResponse getSkills(UUID userId, CareerAnalyticsFilter filter) {
        // Strictly exclude stale matches and inactive/expired jobs while retaining valid below-threshold matches.
        List<JobMatch> matches = jobMatchRepository.findAllCurrentEligibleWithJobAndCompanyByUserId(userId);
        List<JobMatch> filteredMatches = matches.stream()
                .filter(m -> filter.inCurrentPeriod(m.getGeneratedAt()))
                .filter(m -> matchesSkillFilter(m, filter))
                .toList();

        // Deduplicate by canonical job ID (keep newest match).
        Map<UUID, JobMatch> uniqueByJob = new LinkedHashMap<>();
        for (JobMatch m : filteredMatches) {
            uniqueByJob.putIfAbsent(m.getJob().getId(), m);
        }

        // Apply alias-aware location filter via bounded IN batches against job_locations.
        if (filter.location() != null && !uniqueByJob.isEmpty()) {
            Set<String> locationAliases = LocationNormalizer.aliasesLower(filter.location());
            List<UUID> jobIds = new ArrayList<>(uniqueByJob.keySet());
            Set<UUID> matchingJobIds = new HashSet<>();
            for (int i = 0; i < jobIds.size(); i += IN_CLAUSE_BATCH_SIZE) {
                List<UUID> chunk = jobIds.subList(i, Math.min(jobIds.size(), i + IN_CLAUSE_BATCH_SIZE));
                for (JobLocation loc : jobLocationRepository.findByJobIdIn(chunk)) {
                    if (matchesLocationAliases(loc, locationAliases)) {
                        matchingJobIds.add(loc.getJob().getId());
                    }
                }
            }
            uniqueByJob.keySet().retainAll(matchingJobIds);
        }

        // Fetch match explanations in bounded IN batches (never an unbounded SQL IN clause).
        List<UUID> matchIds = uniqueByJob.values().stream().map(JobMatch::getId).toList();
        Map<UUID, MatchExplanation> explanationByMatchId = new HashMap<>();
        for (int i = 0; i < matchIds.size(); i += IN_CLAUSE_BATCH_SIZE) {
            List<UUID> chunk = matchIds.subList(i, Math.min(matchIds.size(), i + IN_CLAUSE_BATCH_SIZE));
            for (MatchExplanation me : matchExplanationRepository.findByJobMatchIdIn(chunk)) {
                explanationByMatchId.put(me.getJobMatch().getId(), me);
            }
        }

        class SkillAgg {
            String displayName;
            final Set<UUID> requiredJobs = new LinkedHashSet<>();
            final Set<UUID> preferredJobs = new LinkedHashSet<>();
            final Set<UUID> allJobs = new LinkedHashSet<>();
            final Set<UUID> matchedJobs = new LinkedHashSet<>();
            final Set<UUID> missingReqJobs = new LinkedHashSet<>();
            final Set<UUID> missingPrefJobs = new LinkedHashSet<>();
            final Set<String> companies = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            final Set<String> roles = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        }

        Map<String, SkillAgg> aggMap = new LinkedHashMap<>();
        long jobsWithSkillRequirements = 0;
        long totalRequiredMentions = 0;
        long matchedRequiredMentions = 0;
        boolean hasResumeEvidence = false;

        for (JobMatch m : uniqueByJob.values()) {
            if (m.getResumeParseResult() != null || m.getResume() != null) {
                hasResumeEvidence = true;
            }
            MatchExplanation ex = explanationByMatchId.get(m.getId());
            if (ex == null || ex.getDetailsJson() == null || ex.getDetailsJson().isBlank()) {
                continue;
            }

            MatchDetailsPayload details;
            try {
                details = objectMapper.readValue(ex.getDetailsJson(), MatchDetailsPayload.class);
            } catch (Exception e) {
                log.debug("Skipping unreadable details_json for match {}: {}", m.getId(), e.getMessage());
                continue;
            }
            if (details == null || details.skills() == null) {
                continue;
            }

            UUID jobId = m.getJob().getId();
            String companyName = m.getJob().getCompany() != null ? m.getJob().getCompany().getName() : "Unknown";
            String roleTitle = m.getJob().getTitle();

            Set<String> matchedReq = normalizeSkillSet(details.skills().matchedRequired());
            Set<String> missingReq = normalizeSkillSet(details.skills().missingRequired());
            Set<String> matchedPref = normalizeSkillSet(details.skills().matchedPreferred());
            Set<String> missingPref = normalizeSkillSet(details.skills().missingPreferred());

            if (!matchedReq.isEmpty() || !missingReq.isEmpty() || !matchedPref.isEmpty() || !missingPref.isEmpty()) {
                jobsWithSkillRequirements++;
            }

            Set<String> reqAll = new LinkedHashSet<>(matchedReq);
            reqAll.addAll(missingReq);
            totalRequiredMentions += reqAll.size();
            matchedRequiredMentions += matchedReq.size();

            for (String s : matchedReq) {
                SkillAgg a = aggMap.computeIfAbsent(s.toLowerCase(Locale.ROOT), k -> new SkillAgg());
                if (a.displayName == null) a.displayName = s;
                a.requiredJobs.add(jobId);
                a.allJobs.add(jobId);
                a.matchedJobs.add(jobId);
                a.companies.add(companyName);
                if (roleTitle != null) a.roles.add(roleTitle);
            }
            for (String s : missingReq) {
                SkillAgg a = aggMap.computeIfAbsent(s.toLowerCase(Locale.ROOT), k -> new SkillAgg());
                if (a.displayName == null) a.displayName = s;
                a.requiredJobs.add(jobId);
                a.allJobs.add(jobId);
                a.missingReqJobs.add(jobId);
                a.companies.add(companyName);
                if (roleTitle != null) a.roles.add(roleTitle);
            }
            for (String s : matchedPref) {
                SkillAgg a = aggMap.computeIfAbsent(s.toLowerCase(Locale.ROOT), k -> new SkillAgg());
                if (a.displayName == null) a.displayName = s;
                a.preferredJobs.add(jobId);
                a.allJobs.add(jobId);
                a.matchedJobs.add(jobId);
                a.companies.add(companyName);
                if (roleTitle != null) a.roles.add(roleTitle);
            }
            for (String s : missingPref) {
                SkillAgg a = aggMap.computeIfAbsent(s.toLowerCase(Locale.ROOT), k -> new SkillAgg());
                if (a.displayName == null) a.displayName = s;
                a.preferredJobs.add(jobId);
                a.allJobs.add(jobId);
                a.missingPrefJobs.add(jobId);
                a.companies.add(companyName);
                if (roleTitle != null) a.roles.add(roleTitle);
            }
        }

        List<SkillDemandItem> allItems = aggMap.entrySet().stream()
                .map(e -> {
                    SkillAgg a = e.getValue();
                    long total = a.allJobs.size();
                    long matched = a.matchedJobs.size();
                    return new SkillDemandItem(
                            e.getKey(),
                            a.displayName,
                            a.requiredJobs.size(),
                            a.preferredJobs.size(),
                            total,
                            matched,
                            a.missingReqJobs.size(),
                            a.missingPrefJobs.size(),
                            percent(matched, total),
                            a.companies.size(),
                            limitList(new ArrayList<>(a.companies), 10),
                            limitList(new ArrayList<>(a.roles), 6),
                            limitList(new ArrayList<>(a.allJobs), 12)
                    );
                })
                .toList();

        List<SkillDemandItem> mostRequested = allItems.stream()
                .sorted(Comparator.comparingLong(SkillDemandItem::totalDistinctJobs).reversed()
                        .thenComparingLong(SkillDemandItem::requiredByJobs).reversed()
                        .thenComparing(SkillDemandItem::skillName))
                .limit(15)
                .toList();

        List<SkillDemandItem> mostMatched = allItems.stream()
                .filter(i -> i.matchedInJobs() > 0)
                .sorted(Comparator.comparingLong(SkillDemandItem::matchedInJobs).reversed()
                        .thenComparing(SkillDemandItem::skillName))
                .limit(12)
                .toList();

        List<SkillDemandItem> missingRequired = allItems.stream()
                .filter(i -> i.missingRequiredInJobs() > 0)
                .sorted(Comparator.comparingLong(SkillDemandItem::missingRequiredInJobs).reversed()
                        .thenComparingLong(SkillDemandItem::companyCount).reversed()
                        .thenComparing(SkillDemandItem::skillName))
                .limit(12)
                .toList();

        List<SkillDemandItem> missingPreferred = allItems.stream()
                .filter(i -> i.missingPreferredInJobs() > 0)
                .sorted(Comparator.comparingLong(SkillDemandItem::missingPreferredInJobs).reversed()
                        .thenComparingLong(SkillDemandItem::companyCount).reversed()
                        .thenComparing(SkillDemandItem::skillName))
                .limit(12)
                .toList();

        List<SkillDemandItem> resumeSupported = allItems.stream()
                .filter(i -> i.matchedInJobs() > 0 && i.missingRequiredInJobs() == 0)
                .sorted(Comparator.comparingLong(SkillDemandItem::matchedInJobs).reversed())
                .limit(12)
                .toList();

        // Transparent, deterministic priority ranking:
        // missingRequired * 3.0 + missingPreferred * 1.0 + companyCount * 1.5
        long analyzedCount = uniqueByJob.size();
        List<SkillPriorityItem> priorities = allItems.stream()
                .filter(i -> i.missingRequiredInJobs() > 0 || i.missingPreferredInJobs() > 0)
                .map(i -> {
                    double rawScore = (i.missingRequiredInJobs() * 3.0)
                            + (i.missingPreferredInJobs() * 1.0)
                            + (i.companyCount() * 1.5);
                    long missingTotal = i.missingRequiredInJobs() + i.missingPreferredInJobs();
                    String rationale = i.missingRequiredInJobs() > 0
                            ? i.skillName() + " appears as a required skill in " + i.requiredByJobs()
                            + " of your " + analyzedCount + " analyzed opportunities across " + i.companyCount()
                            + " compan" + (i.companyCount() == 1 ? "y" : "ies")
                            + ". No matching evidence was detected in " + i.missingRequiredInJobs() + " required role"
                            + (i.missingRequiredInJobs() == 1 ? "" : "s") + "."
                            : i.skillName() + " appears as a preferred skill in " + i.preferredByJobs()
                            + " analyzed opportunities without detected evidence.";
                    return new SkillPriorityItem(
                            i.skillKey(),
                            i.skillName(),
                            BigDecimal.valueOf(rawScore).setScale(1, RoundingMode.HALF_UP),
                            i.requiredByJobs(),
                            i.preferredByJobs(),
                            missingTotal,
                            i.companyCount(),
                            rationale,
                            i.companies(),
                            i.jobIds()
                    );
                })
                .sorted(Comparator.comparing(SkillPriorityItem::priorityScore).reversed()
                        .thenComparing(SkillPriorityItem::skillName))
                .limit(10)
                .toList();

        return new SkillIntelligenceResponse(
                toFilterMeta(filter),
                "CURRENT_MATCHES",
                analyzedCount,
                jobsWithSkillRequirements,
                percent(matchedRequiredMentions, totalRequiredMentions),
                totalRequiredMentions,
                matchedRequiredMentions,
                hasResumeEvidence,
                mostRequested,
                mostMatched,
                missingRequired,
                missingPreferred,
                resumeSupported,
                priorities,
                "Derived strictly from your latest job match explanations deduplicated by canonical job ID using controlled skill aliases (Java and JavaScript remain separate). Priority score = (missing required × 3.0) + (missing preferred × 1.0) + (distinct companies × 1.5). Missing evidence reflects what was not detected in your matched profile/resume, not necessarily what you lack."
        );
    }

    @Transactional(readOnly = true)
    public CompanyInsightsResponse getCompanies(
            UUID userId,
            CareerAnalyticsFilter filter,
            String q,
            String sortBy,
            String sortDir,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(MAX_COMPANY_PAGE_SIZE, Math.max(1, size));

        List<Application> scopedApps = applyAttributeFilters(applicationRepository.findByUserId(userId), filter);
        Map<UUID, Set<ApplicationStatus>> reachedMap = buildReachedStatusesMap(userId);

        String search = (q == null || q.isBlank()) ? null : q.trim().toLowerCase(Locale.ROOT);
        Map<String, List<Application>> byCompany = new LinkedHashMap<>();
        for (Application a : scopedApps) {
            Instant ref = a.getAppliedAt() != null ? a.getAppliedAt() : a.getCreatedAt();
            if (!filter.inCurrentPeriod(ref)) continue;
            String companyName = resolveCompanyName(a);
            if (search != null && !companyName.toLowerCase(Locale.ROOT).contains(search)) continue;
            byCompany.computeIfAbsent(companyName, k -> new ArrayList<>()).add(a);
        }

        List<CompanyPerformanceItem> rows = new ArrayList<>();
        for (Map.Entry<String, List<Application>> entry : byCompany.entrySet()) {
            List<Application> apps = entry.getValue();
            List<Application> submitted = apps.stream().filter(a -> a.getAppliedAt() != null).toList();
            long shortlists = countWithMilestone(submitted, reachedMap, Set.of(ApplicationStatus.SHORTLISTED));
            long interviews = countWithMilestone(submitted, reachedMap, Set.of(ApplicationStatus.INTERVIEW));
            long offers = countWithMilestone(submitted, reachedMap, OFFER_MILESTONE_STATUSES);

            Map<String, Long> statuses = new TreeMap<>();
            Instant lastInteraction = null;
            for (Application a : apps) {
                statuses.merge(a.getStatus().name(), 1L, Long::sum);
                Instant t = a.getUpdatedAt() != null ? a.getUpdatedAt() : a.getAppliedAt();
                if (t != null && (lastInteraction == null || t.isAfter(lastInteraction))) {
                    lastInteraction = t;
                }
            }

            List<CompanyApplicationItem> drilldown = apps.stream()
                    .sorted(Comparator.comparing(
                            (Application a) -> a.getAppliedAt() != null ? a.getAppliedAt() : a.getCreatedAt(),
                            Comparator.nullsLast(Comparator.reverseOrder())))
                    .limit(20)
                    .map(a -> new CompanyApplicationItem(
                            a.getId(),
                            a.getJob().getId(),
                            resolveJobTitle(a),
                            a.getStatus().name(),
                            a.getAppliedAt(),
                            a.getUpdatedAt(),
                            a.getSnapshotMatchScore(),
                            a.getSnapshotResumeName()
                    ))
                    .toList();

            rows.add(new CompanyPerformanceItem(
                    entry.getKey(),
                    apps.size(),
                    submitted.size(),
                    shortlists,
                    interviews,
                    offers,
                    statuses,
                    lastInteraction,
                    averageSnapshotScore(submitted),
                    countScoreSamples(submitted),
                    drilldown
            ));
        }

        Comparator<CompanyPerformanceItem> cmp = switch (sortBy == null ? "applications" : sortBy.trim().toLowerCase(Locale.ROOT)) {
            case "company" -> Comparator.comparing(CompanyPerformanceItem::companyName, String.CASE_INSENSITIVE_ORDER);
            case "submitted" -> Comparator.comparingLong(CompanyPerformanceItem::submittedCount);
            case "interviews" -> Comparator.comparingLong(CompanyPerformanceItem::interviewsCount);
            case "offers" -> Comparator.comparingLong(CompanyPerformanceItem::offersCount);
            case "score" -> Comparator.comparing(CompanyPerformanceItem::averageMatchScore, Comparator.nullsLast(Comparator.naturalOrder()));
            case "recent" -> Comparator.comparing(CompanyPerformanceItem::lastInteractionAt, Comparator.nullsLast(Comparator.naturalOrder()));
            default -> Comparator.comparingLong(CompanyPerformanceItem::applicationsCount);
        };
        if (!"asc".equalsIgnoreCase(sortDir)) {
            cmp = cmp.reversed();
        }
        rows.sort(cmp.thenComparing(CompanyPerformanceItem::companyName, String.CASE_INSENSITIVE_ORDER));

        long totalCompanies = rows.size();
        int totalPages = totalCompanies == 0 ? 0 : (int) Math.ceil((double) totalCompanies / safeSize);
        int fromIdx = Math.min(rows.size(), safePage * safeSize);
        int toIdx = Math.min(rows.size(), fromIdx + safeSize);

        return new CompanyInsightsResponse(
                toFilterMeta(filter),
                totalCompanies,
                safePage,
                safeSize,
                totalPages,
                rows.subList(fromIdx, toIdx),
                "Reflects strictly your personal application history in the selected period. Does not represent external company-wide hiring rates, reputation, or acceptance probabilities."
        );
    }

    @Transactional(readOnly = true)
    public CareerInsightsResponse getInsights(UUID userId, CareerAnalyticsFilter filter) {
        Instant now = Instant.now();
        LocalDate today = LocalDate.now(filter.zone());
        List<Application> scopedApps = applyAttributeFilters(applicationRepository.findByUserId(userId), filter);
        Map<UUID, Set<ApplicationStatus>> reachedMap = buildReachedStatusesMap(userId);
        List<Resume> allResumes = resumeRepository.findByUserIdOrderByUploadedAtDesc(userId);
        List<ApplicationInterviewRound> allRounds = interviewRoundRepository.findByApplicationUserIdOrderByScheduledAtAsc(userId);
        List<Application> submittedCurrent = scopedApps.stream()
                .filter(a -> a.getAppliedAt() != null && filter.inCurrentPeriod(a.getAppliedAt()))
                .toList();

        List<InsightItem> insights = buildInsightsList(userId, filter, scopedApps, submittedCurrent, reachedMap, allResumes, allRounds, now, today);

        return new CareerInsightsResponse(
                toFilterMeta(filter),
                insights,
                "Generated deterministically from your recorded activity, interview rounds, resume snapshots, and latest non-stale active skill match explanations. Contains no hiring predictions or probability claims."
        );
    }

    private List<InsightItem> buildInsightsList(
            UUID userId,
            CareerAnalyticsFilter filter,
            List<Application> scopedApps,
            List<Application> submittedCurrent,
            Map<UUID, Set<ApplicationStatus>> reachedMap,
            List<Resume> allResumes,
            List<ApplicationInterviewRound> allRounds,
            Instant now,
            LocalDate today
    ) {
        List<InsightItem> insights = new ArrayList<>();
        String periodLabel = formatPeriodLabel(filter);

        Set<UUID> scopedAppIds = new HashSet<>();
        for (Application a : scopedApps) scopedAppIds.add(a.getId());

        // 1. Overdue / upcoming follow-ups
        long overdueFollowUps = scopedApps.stream()
                .filter(a -> a.getFollowUpDate() != null && !TERMINAL_STATUSES.contains(a.getStatus()) && a.getFollowUpDate().isBefore(today))
                .count();
        if (overdueFollowUps > 0) {
            insights.add(new InsightItem(
                    "overdue-followups", "FOLLOW_UP", "ACTION",
                    overdueFollowUps + " overdue follow-up" + (overdueFollowUps == 1 ? "" : "s"),
                    "You have " + overdueFollowUps + " active application" + (overdueFollowUps == 1 ? "" : "s") + " whose follow-up date has passed.",
                    "Computed against " + filter.zone().getId() + " today (" + today + "), excluding terminal statuses.",
                    "Current active applications", overdueFollowUps,
                    "Review Applications", "applications"
            ));
        }

        // 2. Upcoming interviews
        long upcomingInterviews = allRounds.stream()
                .filter(r -> scopedAppIds.contains(r.getApplication().getId()))
                .filter(r -> r.getStatus() == InterviewRoundStatus.SCHEDULED || r.getStatus() == InterviewRoundStatus.RESCHEDULED)
                .filter(r -> r.getScheduledAt() != null && !r.getScheduledAt().isBefore(now))
                .count();
        if (upcomingInterviews > 0) {
            insights.add(new InsightItem(
                    "upcoming-interviews", "INTERVIEW", "ACTION",
                    upcomingInterviews + " upcoming interview round" + (upcomingInterviews == 1 ? "" : "s"),
                    "You have " + upcomingInterviews + " scheduled round" + (upcomingInterviews == 1 ? "" : "s") + " ahead.",
                    "Includes SCHEDULED and RESCHEDULED rounds with future timestamps.",
                    "Upcoming", upcomingInterviews,
                    "Open Interviews", "interviews"
            ));
        }

        // 3. Past interviews awaiting update
        long pastAwaiting = allRounds.stream()
                .filter(r -> scopedAppIds.contains(r.getApplication().getId()))
                .filter(r -> r.getStatus() == InterviewRoundStatus.SCHEDULED || r.getStatus() == InterviewRoundStatus.RESCHEDULED)
                .filter(r -> r.getScheduledAt() != null && r.getScheduledAt().isBefore(now))
                .count();
        if (pastAwaiting > 0) {
            insights.add(new InsightItem(
                    "past-interviews-awaiting", "INTERVIEW", "WARNING",
                    pastAwaiting + " past round" + (pastAwaiting == 1 ? "" : "s") + " awaiting update",
                    "Scheduled interview or assessment dates have passed without a recorded completion or outcome.",
                    "These rounds are excluded from upcoming counts until updated.",
                    "Current", pastAwaiting,
                    "Update Round Status", "interviews"
            ));
        }

        // 4. Conversion observation
        if (!submittedCurrent.isEmpty()) {
            long interviews = countWithMilestone(submittedCurrent, reachedMap, Set.of(ApplicationStatus.INTERVIEW));
            BigDecimal rate = percent(interviews, submittedCurrent.size());
            insights.add(new InsightItem(
                    "conversion-summary", "CONVERSION", interviews > 0 ? "POSITIVE" : "INFO",
                    "Recorded interview conversion: " + rate + "%",
                    "You submitted " + submittedCurrent.size() + " application" + (submittedCurrent.size() == 1 ? "" : "s")
                            + " in " + periodLabel + ". " + interviews + " explicitly reached the interview stage (" + rate + "%).",
                    interviews + " of " + submittedCurrent.size() + " submitted applications recorded an INTERVIEW event.",
                    periodLabel, (long) submittedCurrent.size(),
                    "Inspect Funnel", "applications"
            ));
        }

        // 5. Top repeated missing required skill
        SkillIntelligenceResponse skillIntel = getSkills(userId, filter);
        if (!skillIntel.missingRequiredSkills().isEmpty()) {
            SkillDemandItem top = skillIntel.missingRequiredSkills().get(0);
            insights.add(new InsightItem(
                    "top-skill-gap", "SKILL", "ACTION",
                    "Recurring skill gap: " + top.skillName(),
                    top.skillName() + " appears as a required skill in " + top.requiredByJobs()
                            + " of your " + skillIntel.analyzedJobsCount() + " analyzed opportunities, with missing evidence in "
                            + top.missingRequiredInJobs() + " role" + (top.missingRequiredInJobs() == 1 ? "" : "s") + ".",
                    "Deduplicated by canonical job ID from your latest match explanations.",
                    "Latest matched jobs", skillIntel.analyzedJobsCount(),
                    "Review Skill Priorities", "skills"
            ));
        }

        // 6. Resume comparison observation (reuses already-loaded resumes, apps & events — no duplicate DB reads)
        ResumePerformanceResponse resumePerf = buildResumePerformance(filter, allResumes, scopedApps, reachedMap);
        List<ResumePerformanceItem> eligibleResumes = resumePerf.versions().stream()
                .filter(r -> !r.unattributed() && r.applicationsSubmitted() >= LOW_SAMPLE_THRESHOLD)
                .sorted(Comparator.comparing(ResumePerformanceItem::interviewRate).reversed())
                .toList();
        if (eligibleResumes.size() >= 2) {
            ResumePerformanceItem best = eligibleResumes.get(0);
            ResumePerformanceItem next = eligibleResumes.get(1);
            if (best.interviewRate().compareTo(next.interviewRate()) > 0) {
                insights.add(new InsightItem(
                        "resume-observed-diff", "RESUME", "INFO",
                        best.displayName() + " shows higher observed interview rate",
                        best.displayName() + " recorded " + best.interviewRate() + "% (" + best.interviewsReached()
                                + "/" + best.applicationsSubmitted() + ") vs " + next.displayName() + " at "
                                + next.interviewRate() + "% (" + next.interviewsReached() + "/" + next.applicationsSubmitted() + ").",
                        "Correlation only; role mix, timing, and market conditions differ between versions.",
                        periodLabel, best.applicationsSubmitted() + next.applicationsSubmitted(),
                        "Compare Resumes", "resumes"
                ));
            }
        }

        // 7. New user / no submitted apps prompt
        if (submittedCurrent.isEmpty() && insights.isEmpty()) {
            insights.add(new InsightItem(
                    "get-started", "ONBOARDING", "INFO",
                    "Start tracking submitted applications",
                    "Your personalized career insights will populate as soon as you record submitted applications and analyze job matches.",
                    "No submitted applications recorded in " + periodLabel + ".",
                    periodLabel, 0L,
                    "Discover Jobs", "discover"
            ));
        }

        return insights;
    }

    private List<TimelineBucket> buildTimeline(
            List<Application> current,
            List<Application> previous,
            CareerAnalyticsFilter filter,
            String granularity
    ) {
        LocalDate end = filter.toDate();
        LocalDate start = filter.fromDate();
        if (start == null) {
            start = current.stream()
                    .map(a -> a.getAppliedAt().atZone(filter.zone()).toLocalDate())
                    .min(LocalDate::compareTo)
                    .orElse(end.minusDays(29));
        }

        Map<LocalDate, Long> curByDay = countByLocalDate(current, filter.zone());
        Map<LocalDate, Long> prevByDay = countByLocalDate(previous, filter.zone());

        List<TimelineBucket> buckets = new ArrayList<>();
        if ("DAILY".equals(granularity)) {
            long totalDays = ChronoUnit.DAYS.between(start, end) + 1;
            LocalDate cursor = start;
            for (long i = 0; i < totalDays; i++) {
                long curVal = curByDay.getOrDefault(cursor, 0L);
                long prevVal = (filter.comparisonAvailable() && filter.previousFromDate() != null)
                        ? prevByDay.getOrDefault(filter.previousFromDate().plusDays(i), 0L)
                        : 0L;
                buckets.add(new TimelineBucket(cursor.format(SHORT_DATE), cursor, cursor, curVal, prevVal));
                cursor = cursor.plusDays(1);
            }
        } else if ("WEEKLY".equals(granularity)) {
            LocalDate curStart = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            int idx = 0;
            while (!curStart.isAfter(end)) {
                LocalDate curEnd = curStart.plusDays(6);
                long curSum = sumRange(curByDay, curStart.isBefore(start) ? start : curStart, curEnd.isAfter(end) ? end : curEnd);
                long prevSum = 0;
                if (filter.comparisonAvailable() && filter.previousFromDate() != null) {
                    LocalDate pStart = filter.previousFromDate().plusDays(idx * 7L);
                    LocalDate pEnd = pStart.plusDays(6);
                    prevSum = sumRange(prevByDay, pStart, pEnd);
                }
                buckets.add(new TimelineBucket(curStart.format(SHORT_DATE), curStart, curEnd, curSum, prevSum));
                curStart = curStart.plusDays(7);
                idx++;
            }
        } else {
            YearMonth ym = YearMonth.from(start);
            YearMonth endYm = YearMonth.from(end);
            while (!ym.isAfter(endYm)) {
                LocalDate mStart = ym.atDay(1);
                LocalDate mEnd = ym.atEndOfMonth();
                long curSum = sumRange(curByDay, mStart.isBefore(start) ? start : mStart, mEnd.isAfter(end) ? end : mEnd);
                buckets.add(new TimelineBucket(ym.format(MONTH_LABEL), mStart, mEnd, curSum, 0L));
                ym = ym.plusMonths(1);
            }
        }
        return buckets;
    }

    private List<CalendarDay> buildActivityCalendar(List<Application> submittedAllTime, CareerAnalyticsFilter filter) {
        LocalDate end = filter.toDate();
        LocalDate start = end.minusDays(181); // 26 weeks (~6 months) clean visual matrix
        Map<LocalDate, Long> byDay = countByLocalDate(submittedAllTime, filter.zone());
        List<CalendarDay> days = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            days.add(new CalendarDay(d, byDay.getOrDefault(d, 0L), d.getDayOfWeek().getValue()));
        }
        return days;
    }

    private List<TrendPoint> buildCompactDailyTrend(List<Application> submittedCurrent, CareerAnalyticsFilter filter) {
        if (filter.fromDate() == null) return List.of();
        long days = ChronoUnit.DAYS.between(filter.fromDate(), filter.toDate()) + 1;
        if (days > 90) return List.of();
        Map<LocalDate, Long> byDay = countByLocalDate(submittedCurrent, filter.zone());
        List<TrendPoint> points = new ArrayList<>();
        for (LocalDate d = filter.fromDate(); !d.isAfter(filter.toDate()); d = d.plusDays(1)) {
            points.add(new TrendPoint(d.format(SHORT_DATE), d, BigDecimal.valueOf(byDay.getOrDefault(d, 0L))));
        }
        return points;
    }

    private List<MilestoneCount> buildMilestones(List<Application> submitted, Map<UUID, Set<ApplicationStatus>> reachedMap) {
        long denom = submitted.size();
        long shortlisted = countWithMilestone(submitted, reachedMap, Set.of(ApplicationStatus.SHORTLISTED));
        long assessment = countWithMilestone(submitted, reachedMap, Set.of(ApplicationStatus.ASSESSMENT));
        long interview = countWithMilestone(submitted, reachedMap, Set.of(ApplicationStatus.INTERVIEW));
        long offer = countWithMilestone(submitted, reachedMap, OFFER_MILESTONE_STATUSES);
        long accepted = countWithMilestone(submitted, reachedMap, Set.of(ApplicationStatus.OFFER_ACCEPTED));

        return List.of(
                new MilestoneCount("SUBMITTED", "Submitted", denom, denom, percent(denom, denom), "applied_at IS NOT NULL"),
                new MilestoneCount("SHORTLISTED", "Shortlisted", shortlisted, denom, percent(shortlisted, denom), "Explicit SHORTLISTED event"),
                new MilestoneCount("ASSESSMENT", "Assessment", assessment, denom, percent(assessment, denom), "Explicit ASSESSMENT event"),
                new MilestoneCount("INTERVIEW", "Interview", interview, denom, percent(interview, denom), "Explicit INTERVIEW event"),
                new MilestoneCount("OFFER", "Offer", offer, denom, percent(offer, denom), "Explicit OFFER / ACCEPTED / DECLINED event"),
                new MilestoneCount("OFFER_ACCEPTED", "Offer Accepted", accepted, denom, percent(accepted, denom), "Explicit OFFER_ACCEPTED event")
        );
    }

    private FilterOptions buildFilterOptions(List<Application> allApps, List<Resume> allResumes) {
        Set<String> companies = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> roles = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> locations = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> employmentTypes = new TreeSet<>();
        Set<String> workModes = new TreeSet<>();

        for (Application a : allApps) {
            String c = resolveCompanyName(a);
            if (!c.isBlank()) companies.add(c);
            String r = resolveJobTitle(a);
            if (!r.isBlank()) roles.add(r);
            String loc = a.getSnapshotLocation();
            if (loc != null && !loc.isBlank()) locations.add(loc.trim());
            if (a.getJob().getEmploymentType() != null) employmentTypes.add(a.getJob().getEmploymentType().name());
            if (a.getJob().getWorkMode() != null) workModes.add(a.getJob().getWorkMode().name());
        }

        List<ResumeFilterOption> resumeOpts = allResumes.stream()
                .map(r -> new ResumeFilterOption(
                        r.getId(),
                        r.getDisplayName() != null && !r.getDisplayName().isBlank() ? r.getDisplayName() : r.getFileName(),
                        r.getVersionNumber(),
                        r.isPrimary(),
                        false
                ))
                .toList();

        return new FilterOptions(
                new ArrayList<>(companies),
                new ArrayList<>(roles),
                new ArrayList<>(locations),
                new ArrayList<>(employmentTypes),
                new ArrayList<>(workModes),
                resumeOpts
        );
    }

    private List<Application> applyAttributeFilters(List<Application> apps, CareerAnalyticsFilter filter) {
        return apps.stream().filter(a -> {
            if (filter.company() != null) {
                String c = resolveCompanyName(a).toLowerCase(Locale.ROOT);
                if (!c.contains(filter.company().toLowerCase(Locale.ROOT))) return false;
            }
            if (filter.role() != null) {
                String r = resolveJobTitle(a).toLowerCase(Locale.ROOT);
                if (!r.contains(filter.role().toLowerCase(Locale.ROOT))) return false;
            }
            if (filter.location() != null) {
                String loc = a.getSnapshotLocation() == null ? "" : a.getSnapshotLocation().toLowerCase(Locale.ROOT);
                Set<String> aliases = LocationNormalizer.aliasesLower(filter.location());
                boolean matched = false;
                for (String alias : aliases) {
                    if (loc.contains(alias)) {
                        matched = true;
                        break;
                    }
                }
                if (!matched) return false;
            }
            if (filter.employmentType() != null) {
                String et = a.getJob().getEmploymentType() == null ? "" : a.getJob().getEmploymentType().name();
                if (!et.equalsIgnoreCase(filter.employmentType())) return false;
            }
            if (filter.workMode() != null) {
                String wm = a.getJob().getWorkMode() == null ? "" : a.getJob().getWorkMode().name();
                if (!wm.equalsIgnoreCase(filter.workMode())) return false;
            }
            if (filter.resumeId() != null) {
                if (a.getResume() == null || !filter.resumeId().equals(a.getResume().getId())) return false;
            }
            return true;
        }).toList();
    }

    private boolean matchesSkillFilter(JobMatch m, CareerAnalyticsFilter filter) {
        if (filter.company() != null) {
            String c = m.getJob().getCompany() == null ? "" : m.getJob().getCompany().getName().toLowerCase(Locale.ROOT);
            if (!c.contains(filter.company().toLowerCase(Locale.ROOT))) return false;
        }
        if (filter.role() != null) {
            String t = m.getJob().getTitle() == null ? "" : m.getJob().getTitle().toLowerCase(Locale.ROOT);
            if (!t.contains(filter.role().toLowerCase(Locale.ROOT))) return false;
        }
        if (filter.employmentType() != null) {
            String et = m.getJob().getEmploymentType() == null ? "" : m.getJob().getEmploymentType().name();
            if (!et.equalsIgnoreCase(filter.employmentType())) return false;
        }
        if (filter.workMode() != null) {
            String wm = m.getJob().getWorkMode() == null ? "" : m.getJob().getWorkMode().name();
            if (!wm.equalsIgnoreCase(filter.workMode())) return false;
        }
        if (filter.resumeId() != null) {
            if (m.getResume() == null || !filter.resumeId().equals(m.getResume().getId())) return false;
        }
        return true;
    }

    private static boolean matchesLocationAliases(JobLocation loc, Set<String> aliases) {
        if (loc == null || aliases.isEmpty()) return false;
        String city = loc.getCity() == null ? "" : loc.getCity().toLowerCase(Locale.ROOT);
        String raw = loc.getRawLocationText() == null ? "" : loc.getRawLocationText().toLowerCase(Locale.ROOT);
        String state = loc.getState() == null ? "" : loc.getState().toLowerCase(Locale.ROOT);
        for (String alias : aliases) {
            if (city.contains(alias) || raw.contains(alias) || state.contains(alias)) {
                return true;
            }
        }
        return false;
    }

    private Map<UUID, Set<ApplicationStatus>> buildReachedStatusesMap(UUID userId) {
        List<ApplicationEvent> events = eventRepository.findAllByUserIdOrderByOccurredAtAsc(userId);
        Map<UUID, Set<ApplicationStatus>> map = new HashMap<>();
        for (ApplicationEvent ev : events) {
            if (ev.getToStatus() != null) {
                map.computeIfAbsent(ev.getApplication().getId(), k -> EnumSet.noneOf(ApplicationStatus.class))
                        .add(ev.getToStatus());
            }
        }
        return map;
    }

    private static long countWithMilestone(
            List<Application> apps,
            Map<UUID, Set<ApplicationStatus>> reachedMap,
            Set<ApplicationStatus> targetStatuses
    ) {
        long count = 0;
        for (Application a : apps) {
            Set<ApplicationStatus> reached = reachedMap.get(a.getId());
            if (reached != null) {
                for (ApplicationStatus target : targetStatuses) {
                    if (reached.contains(target)) {
                        count++;
                        break;
                    }
                }
            }
        }
        return count;
    }

    private static Map<LocalDate, Long> countByLocalDate(List<Application> apps, ZoneId zone) {
        Map<LocalDate, Long> map = new HashMap<>();
        for (Application a : apps) {
            if (a.getAppliedAt() != null) {
                LocalDate d = a.getAppliedAt().atZone(zone).toLocalDate();
                map.merge(d, 1L, Long::sum);
            }
        }
        return map;
    }

    private static long sumRange(Map<LocalDate, Long> byDay, LocalDate start, LocalDate end) {
        long sum = 0;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            sum += byDay.getOrDefault(d, 0L);
        }
        return sum;
    }

    private static BigDecimal averageSnapshotScore(List<Application> apps) {
        List<BigDecimal> scores = apps.stream()
                .map(Application::getSnapshotMatchScore)
                .filter(Objects::nonNull)
                .toList();
        if (scores.isEmpty()) return null;
        BigDecimal sum = scores.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(scores.size()), 2, RoundingMode.HALF_UP);
    }

    private static int countScoreSamples(List<Application> apps) {
        int n = 0;
        for (Application a : apps) {
            if (a.getSnapshotMatchScore() != null) n++;
        }
        return n;
    }

    private static KpiMetric countKpi(
            String key, String label, long current, long previous,
            boolean comparisonAvailable, String basis, String explanation, List<TrendPoint> trend
    ) {
        BigDecimal cur = BigDecimal.valueOf(current);
        BigDecimal prev = comparisonAvailable ? BigDecimal.valueOf(previous) : null;
        BigDecimal absDelta = comparisonAvailable ? BigDecimal.valueOf(current - previous) : null;
        boolean hasPrevData = comparisonAvailable && previous > 0;
        BigDecimal pctDelta = hasPrevData
                ? BigDecimal.valueOf(current - previous).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(previous), 2, RoundingMode.HALF_UP)
                : null;
        String note = !comparisonAvailable
                ? "All-time view has no previous comparison period."
                : (previous == 0 ? "Insufficient comparison data" : null);
        return new KpiMetric(key, label, cur, prev, absDelta, pctDelta, "PERCENT",
                current, null, hasPrevData, note, basis, explanation, trend);
    }

    private static KpiMetric rateKpi(
            String key, String label, BigDecimal currentRate, BigDecimal prevRate,
            long curNum, long curDenom, long prevDenom,
            boolean comparisonAvailable, String basis, String explanation
    ) {
        boolean hasPrev = comparisonAvailable && prevDenom > 0;
        BigDecimal absDelta = hasPrev ? currentRate.subtract(prevRate).setScale(2, RoundingMode.HALF_UP) : null;
        String note = curDenom == 0
                ? "Insufficient data (0 submitted)"
                : (!comparisonAvailable ? "All-time view has no previous comparison period."
                : (prevDenom == 0 ? "Insufficient comparison data" : null));
        return new KpiMetric(key, label, curDenom > 0 ? currentRate : null, hasPrev ? prevRate : null,
                absDelta, absDelta, "PERCENTAGE_POINTS",
                curNum, curDenom, hasPrev, note, basis, explanation, List.of());
    }

    private static KpiMetric scoreKpi(
            String key, String label, BigDecimal curAvg, BigDecimal prevAvg,
            int curSamples, int prevSamples, boolean comparisonAvailable, String explanation
    ) {
        boolean hasPrev = comparisonAvailable && prevAvg != null && prevSamples > 0 && curAvg != null;
        BigDecimal delta = hasPrev ? curAvg.subtract(prevAvg).setScale(2, RoundingMode.HALF_UP) : null;
        String note = curSamples == 0
                ? "No recorded submission match scores"
                : (!comparisonAvailable ? "All-time view has no previous comparison period."
                : (prevSamples == 0 ? "Insufficient comparison data" : null));
        return new KpiMetric(key, label, curAvg, hasPrev ? prevAvg : null,
                delta, delta, "SCORE",
                null, (long) curSamples, hasPrev, note, "SUBMITTED_IN_PERIOD", explanation, List.of());
    }

    private static KpiMetric currentCountKpi(String key, String label, long value, String explanation) {
        return new KpiMetric(key, label, BigDecimal.valueOf(value), null, null, null, "COUNT",
                value, null, false, null, "CURRENT_STATE", explanation, List.of());
    }

    static BigDecimal percent(long numerator, long denominator) {
        if (denominator <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(numerator)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }

    static BigDecimal median(List<Double> values) {
        if (values == null || values.isEmpty()) return null;
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        double m = (n % 2 == 1) ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
        return BigDecimal.valueOf(m).setScale(1, RoundingMode.HALF_UP);
    }

    static String normalizeSkillName(String raw) {
        if (raw == null) return null;
        String cleaned = raw.trim().replaceAll("\\s+", " ");
        if (cleaned.isEmpty()) return null;
        String lower = cleaned.toLowerCase(Locale.ROOT);
        // Controlled alias map strictly keeping Java and JavaScript separate.
        String aliased = SKILL_ALIASES.get(lower);
        if (aliased != null) {
            return aliased;
        }
        return cleaned;
    }

    private static Set<String> normalizeSkillSet(List<String> skills) {
        Set<String> out = new LinkedHashSet<>();
        if (skills == null) return out;
        for (String s : skills) {
            String n = normalizeSkillName(s);
            if (n != null) out.add(n);
        }
        return out;
    }

    private static Map<String, String> buildSkillAliases() {
        Map<String, String> m = new HashMap<>();
        m.put("java", "Java");
        m.put("core java", "Java");
        m.put("java 17", "Java");
        m.put("java 21", "Java");
        m.put("javascript", "JavaScript");
        m.put("js", "JavaScript");
        m.put("ecmascript", "JavaScript");
        m.put("typescript", "TypeScript");
        m.put("ts", "TypeScript");
        m.put("springboot", "Spring Boot");
        m.put("spring-boot", "Spring Boot");
        m.put("spring boot", "Spring Boot");
        m.put("reactjs", "React");
        m.put("react.js", "React");
        m.put("react", "React");
        m.put("nodejs", "Node.js");
        m.put("node.js", "Node.js");
        m.put("node", "Node.js");
        m.put("postgres", "PostgreSQL");
        m.put("postgresql", "PostgreSQL");
        m.put("k8s", "Kubernetes");
        m.put("kubernetes", "Kubernetes");
        m.put("docker", "Docker");
        m.put("python", "Python");
        m.put("py", "Python");
        m.put("aws", "AWS");
        m.put("amazon web services", "AWS");
        m.put("gcp", "GCP");
        m.put("sql", "SQL");
        m.put("git", "Git");
        m.put("rest api", "REST APIs");
        m.put("rest apis", "REST APIs");
        m.put("restful api", "REST APIs");
        m.put("microservices", "Microservices");
        m.put("redis", "Redis");
        m.put("kafka", "Kafka");
        m.put("mongodb", "MongoDB");
        return m;
    }

    private static String normalizeGranularity(String param) {
        if (param == null || param.isBlank()) return "DAILY";
        String g = param.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("DAILY", "WEEKLY", "MONTHLY").contains(g)) {
            throw new BusinessValidationException("Invalid granularity '" + param + "'. Supported: DAILY, WEEKLY, MONTHLY.");
        }
        return g;
    }

    private static String resolveCompanyName(Application a) {
        if (a == null) return "Unknown";
        if (a.getSnapshotCompanyName() != null && !a.getSnapshotCompanyName().isBlank()) {
            return a.getSnapshotCompanyName().trim();
        }
        if (a.getJob() != null && a.getJob().getCompany() != null && a.getJob().getCompany().getName() != null) {
            return a.getJob().getCompany().getName().trim();
        }
        return "Unknown";
    }

    private static String resolveJobTitle(Application a) {
        if (a == null) return "Untitled";
        if (a.getSnapshotJobTitle() != null && !a.getSnapshotJobTitle().isBlank()) {
            return a.getSnapshotJobTitle().trim();
        }
        if (a.getJob() != null && a.getJob().getTitle() != null) {
            return a.getJob().getTitle().trim();
        }
        return "Untitled";
    }

    private static AppliedFilterMeta toFilterMeta(CareerAnalyticsFilter f) {
        return new AppliedFilterMeta(
                f.range(), f.fromDate(), f.toDate(), f.zone().getId(),
                f.previousFromDate(), f.previousToDate(), f.comparisonAvailable(),
                f.company(), f.role(), f.location(), f.employmentType(), f.workMode(), f.resumeId()
        );
    }

    private static String formatPeriodLabel(CareerAnalyticsFilter f) {
        return switch (f.range()) {
            case "7d" -> "the last 7 days";
            case "30d" -> "the last 30 days";
            case "90d" -> "the last 90 days";
            case "6m" -> "the last 6 months";
            case "this_year" -> "this year";
            case "all_time" -> "all time";
            case "custom" -> f.fromDate() + " to " + f.toDate();
            default -> f.range();
        };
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

    private static <T> List<T> limitList(List<T> list, int max) {
        return list.size() <= max ? list : list.subList(0, max);
    }
}
