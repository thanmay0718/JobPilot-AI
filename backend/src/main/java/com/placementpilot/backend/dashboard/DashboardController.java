package com.placementpilot.backend.dashboard;

import com.placementpilot.backend.application.dto.ApplicationDtos.ApplicationStatisticsResponse;
import com.placementpilot.backend.application.service.ApplicationStatisticsService;
import com.placementpilot.backend.job.service.JobQueryService;
import com.placementpilot.backend.matching.entity.MatchQualificationStatus;
import com.placementpilot.backend.matching.repository.JobMatchRepository;
import com.placementpilot.backend.notification.repository.NotificationRepository;
import com.placementpilot.backend.profile.dto.OnboardingStatusResponse;
import com.placementpilot.backend.profile.service.ProfileCompletionService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Aggregated, strictly user-scoped summary endpoint for the authenticated /overview dashboard.
 * Prevents the frontend from computing global totals from partial paginated lists.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboard", description = "Aggregated real-time metrics for the authenticated candidate dashboard")
@SecurityRequirement(name = "bearerAuth")
public class DashboardController {

    private final JobQueryService jobQueryService;
    private final JobMatchRepository jobMatchRepository;
    private final ApplicationStatisticsService applicationStatisticsService;
    private final NotificationRepository notificationRepository;
    private final ProfileCompletionService profileCompletionService;

    public DashboardController(
            JobQueryService jobQueryService,
            JobMatchRepository jobMatchRepository,
            ApplicationStatisticsService applicationStatisticsService,
            NotificationRepository notificationRepository,
            ProfileCompletionService profileCompletionService
    ) {
        this.jobQueryService = jobQueryService;
        this.jobMatchRepository = jobMatchRepository;
        this.applicationStatisticsService = applicationStatisticsService;
        this.notificationRepository = notificationRepository;
        this.profileCompletionService = profileCompletionService;
    }

    public record DashboardSummaryResponse(
            long eligibleOpportunities,
            long qualifiedMatches,
            long unreadNotifications,
            ApplicationStatisticsResponse applicationStats,
            OnboardingStatusResponse onboardingStatus
    ) {
    }

    @GetMapping("/summary")
    @Operation(summary = "Retrieve accurate aggregated metrics for the authenticated candidate dashboard")
    public ResponseEntity<DashboardSummaryResponse> summary(@AuthenticationPrincipal CustomUserDetails principal) {
        UUID userId = principal.getId();
        long eligibleCount = jobQueryService.findEligibleJobIds(userId, PageRequest.of(0, 1)).getTotalElements();
        long qualifiedMatches = jobMatchRepository.countActiveQualifiedLatestMatches(
                userId, MatchQualificationStatus.QUALIFIED);
        long unreadAlerts = notificationRepository.countByUserIdAndInAppVisibleTrueAndReadFalse(userId);
        ApplicationStatisticsResponse appStats = applicationStatisticsService.getStatistics(userId);
        OnboardingStatusResponse onboarding = profileCompletionService.getStatus(userId);

        return ResponseEntity.ok(new DashboardSummaryResponse(
                eligibleCount,
                qualifiedMatches,
                unreadAlerts,
                appStats,
                onboarding
        ));
    }
}
