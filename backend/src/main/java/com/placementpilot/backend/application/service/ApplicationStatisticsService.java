package com.placementpilot.backend.application.service;

import com.placementpilot.backend.application.dto.ApplicationDtos.ApplicationStatisticsResponse;
import com.placementpilot.backend.application.entity.InterviewRoundStatus;
import com.placementpilot.backend.application.entity.InterviewRoundType;
import com.placementpilot.backend.application.repository.ApplicationEventRepository;
import com.placementpilot.backend.application.repository.ApplicationInterviewRoundRepository;
import com.placementpilot.backend.application.repository.ApplicationRepository;
import com.placementpilot.backend.application.repository.SavedJobRepository;
import com.placementpilot.backend.common.model.ApplicationStatus;
import com.placementpilot.backend.notification.entity.NotificationPreference;
import com.placementpilot.backend.notification.repository.NotificationPreferenceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

/**
 * Computes strictly user-scoped application analytics and historical stage
 * conversion rates (using {@code application_events} scoped to submitted
 * applications so later rejections do not erase earlier explicit milestones,
 * and skipped stages are never inferred).
 */
@Service
public class ApplicationStatisticsService {

    private static final List<InterviewRoundType> ASSESSMENT_TYPES = List.of(
            InterviewRoundType.ONLINE_ASSESSMENT,
            InterviewRoundType.CODING_ASSESSMENT,
            InterviewRoundType.APTITUDE_ASSESSMENT
    );

    private static final List<ApplicationStatus> TERMINAL_STATUSES = List.of(
            ApplicationStatus.OFFER_DECLINED,
            ApplicationStatus.REJECTED,
            ApplicationStatus.WITHDRAWN
    );

    private final ApplicationRepository applicationRepository;
    private final ApplicationEventRepository eventRepository;
    private final ApplicationInterviewRoundRepository interviewRoundRepository;
    private final SavedJobRepository savedJobRepository;
    private final NotificationPreferenceRepository preferenceRepository;

    public ApplicationStatisticsService(
            ApplicationRepository applicationRepository,
            ApplicationEventRepository eventRepository,
            ApplicationInterviewRoundRepository interviewRoundRepository,
            SavedJobRepository savedJobRepository,
            NotificationPreferenceRepository preferenceRepository
    ) {
        this.applicationRepository = applicationRepository;
        this.eventRepository = eventRepository;
        this.interviewRoundRepository = interviewRoundRepository;
        this.savedJobRepository = savedJobRepository;
        this.preferenceRepository = preferenceRepository;
    }

    @Transactional(readOnly = true)
    public ApplicationStatisticsResponse getStatistics(UUID userId) {
        ZoneId zone = preferenceRepository.findByUserId(userId)
                .map(NotificationPreference::resolveZoneId)
                .orElse(ZoneId.of(NotificationPreference.DEFAULT_TIMEZONE));

        LocalDate today = LocalDate.now(zone);
        Instant startOfDay = today.atStartOfDay(zone).toInstant();
        Instant startOfWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant();
        Instant startOfMonth = today.withDayOfMonth(1).atStartOfDay(zone).toInstant();

        long totalSaved = savedJobRepository.countByUserId(userId);
        // Consistent submitted-application definition across all numerators and denominators.
        long totalSubmitted = applicationRepository.countByUserIdAndAppliedAtIsNotNull(userId);

        // Count ONLY explicitly recorded milestones for submitted applications (no stage inference).
        long everShortlisted = eventRepository.countDistinctSubmittedApplicationsEverReached(
                userId, List.of(ApplicationStatus.SHORTLISTED));
        long everInterviewed = eventRepository.countDistinctSubmittedApplicationsEverReached(
                userId, List.of(ApplicationStatus.INTERVIEW));
        long everOffered = eventRepository.countDistinctSubmittedApplicationsEverReached(
                userId, List.of(ApplicationStatus.OFFER, ApplicationStatus.OFFER_ACCEPTED,
                        ApplicationStatus.OFFER_DECLINED));

        long underReview = applicationRepository.countByUserIdAndStatus(userId, ApplicationStatus.UNDER_REVIEW);
        long shortlisted = applicationRepository.countByUserIdAndStatus(userId, ApplicationStatus.SHORTLISTED);
        long assessmentsPending = interviewRoundRepository.countByApplicationUserIdAndRoundTypeInAndStatusIn(
                userId, ASSESSMENT_TYPES,
                List.of(InterviewRoundStatus.SCHEDULED, InterviewRoundStatus.RESCHEDULED));
        long offersAccepted = applicationRepository.countByUserIdAndStatus(userId, ApplicationStatus.OFFER_ACCEPTED);
        long offersDeclined = applicationRepository.countByUserIdAndStatus(userId, ApplicationStatus.OFFER_DECLINED);
        long rejections = applicationRepository.countByUserIdAndStatus(userId, ApplicationStatus.REJECTED);
        long withdrawals = applicationRepository.countByUserIdAndStatus(userId, ApplicationStatus.WITHDRAWN);

        long interviewsScheduled = interviewRoundRepository.countByApplicationUserIdAndStatusIn(
                userId, List.of(InterviewRoundStatus.SCHEDULED, InterviewRoundStatus.RESCHEDULED));
        long interviewsCompleted = interviewRoundRepository.countByApplicationUserIdAndStatusIn(
                userId, List.of(InterviewRoundStatus.COMPLETED, InterviewRoundStatus.PASSED,
                        InterviewRoundStatus.FAILED, InterviewRoundStatus.RESULT_PENDING));
        long upcomingInterviews = interviewRoundRepository
                .findByApplicationUserIdAndStatusInAndScheduledAtGreaterThanEqualOrderByScheduledAtAsc(
                        userId, List.of(InterviewRoundStatus.SCHEDULED, InterviewRoundStatus.RESCHEDULED), Instant.now())
                .size();
        long upcomingFollowUps = applicationRepository.countUpcomingFollowUps(userId, today, TERMINAL_STATUSES);

        long submittedToday = applicationRepository.countByUserIdAndAppliedAtGreaterThanEqual(userId, startOfDay);
        long submittedThisWeek = applicationRepository.countByUserIdAndAppliedAtGreaterThanEqual(userId, startOfWeek);
        long submittedThisMonth = applicationRepository.countByUserIdAndAppliedAtGreaterThanEqual(userId, startOfMonth);

        BigDecimal avgScore = applicationRepository.findAverageMatchScoreForSubmitted(userId);
        if (avgScore != null) {
            avgScore = avgScore.setScale(2, RoundingMode.HALF_UP);
        }

        // Exclude undecided offers from the offer acceptance denominator.
        long decidedOffers = offersAccepted + offersDeclined;

        return new ApplicationStatisticsResponse(
                totalSaved,
                totalSubmitted,
                underReview,
                shortlisted,
                assessmentsPending,
                interviewsScheduled,
                interviewsCompleted,
                everOffered,
                offersAccepted,
                offersDeclined,
                rejections,
                withdrawals,
                upcomingInterviews,
                upcomingFollowUps,
                submittedToday,
                submittedThisWeek,
                submittedThisMonth,
                avgScore,
                percent(everShortlisted, totalSubmitted),
                percent(everInterviewed, totalSubmitted),
                percent(everOffered, totalSubmitted),
                percent(offersAccepted, decidedOffers)
        );
    }

    private static BigDecimal percent(long numerator, long denominator) {
        if (denominator <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(numerator)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }
}
