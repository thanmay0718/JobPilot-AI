package com.placementpilot.backend.analytics.controller;

import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.ApplicationPerformanceResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.CareerInsightsResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.CompanyInsightsResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.InterviewPerformanceResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.OverviewResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.ResumePerformanceResponse;
import com.placementpilot.backend.analytics.dto.CareerAnalyticsDtos.SkillIntelligenceResponse;
import com.placementpilot.backend.analytics.service.CareerAnalyticsFilter;
import com.placementpilot.backend.analytics.service.CareerAnalyticsService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Strictly authenticated, read-only Career Analytics API endpoints.
 * User ownership is enforced exclusively via {@link CustomUserDetails}.
 */
@RestController
@RequestMapping("/api/v1/analytics")
@Tag(name = "Career Analytics", description = "Evidence-based job search, interview, resume, skill, and company analytics")
@SecurityRequirement(name = "bearerAuth")
public class CareerAnalyticsController {

    private final CareerAnalyticsService analyticsService;

    public CareerAnalyticsController(CareerAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/overview")
    @Operation(summary = "Career overview KPIs, period comparisons, milestones, and top insights")
    public ResponseEntity<OverviewResponse> overview(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(defaultValue = "30d") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String employmentType,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) UUID resumeId
    ) {
        UUID userId = principal.getId();
        CareerAnalyticsFilter filter = buildFilter(userId, range, from, to, company, role, location, employmentType, workMode, resumeId);
        return ResponseEntity.ok(analyticsService.getOverview(userId, filter));
    }

    @GetMapping("/applications")
    @Operation(summary = "Application timeline, explicit milestones, status distribution, outcomes, and calendar")
    public ResponseEntity<ApplicationPerformanceResponse> applications(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(defaultValue = "30d") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "DAILY") String granularity,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String employmentType,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) UUID resumeId
    ) {
        UUID userId = principal.getId();
        CareerAnalyticsFilter filter = buildFilter(userId, range, from, to, company, role, location, employmentType, workMode, resumeId);
        return ResponseEntity.ok(analyticsService.getApplications(userId, filter, granularity));
    }

    @GetMapping("/interviews")
    @Operation(summary = "Interview round breakdown, median stage timings, and recorded feedback")
    public ResponseEntity<InterviewPerformanceResponse> interviews(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(defaultValue = "30d") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String employmentType,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) UUID resumeId
    ) {
        UUID userId = principal.getId();
        CareerAnalyticsFilter filter = buildFilter(userId, range, from, to, company, role, location, employmentType, workMode, resumeId);
        return ResponseEntity.ok(analyticsService.getInterviews(userId, filter));
    }

    @GetMapping("/resumes")
    @Operation(summary = "Resume version performance using historical application snapshots")
    public ResponseEntity<ResumePerformanceResponse> resumes(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(defaultValue = "30d") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String employmentType,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) UUID resumeId
    ) {
        UUID userId = principal.getId();
        CareerAnalyticsFilter filter = buildFilter(userId, range, from, to, company, role, location, employmentType, workMode, resumeId);
        return ResponseEntity.ok(analyticsService.getResumes(userId, filter));
    }

    @GetMapping("/skills")
    @Operation(summary = "Skill demand, coverage, gaps, and evidence-based improvement priorities")
    public ResponseEntity<SkillIntelligenceResponse> skills(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(defaultValue = "30d") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String employmentType,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) UUID resumeId
    ) {
        UUID userId = principal.getId();
        CareerAnalyticsFilter filter = buildFilter(userId, range, from, to, company, role, location, employmentType, workMode, resumeId);
        return ResponseEntity.ok(analyticsService.getSkills(userId, filter));
    }

    @GetMapping("/companies")
    @Operation(summary = "Personal application history aggregated by company with drill-down")
    public ResponseEntity<CompanyInsightsResponse> companies(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(defaultValue = "30d") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String employmentType,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) UUID resumeId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "applications") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        UUID userId = principal.getId();
        CareerAnalyticsFilter filter = buildFilter(userId, range, from, to, company, role, location, employmentType, workMode, resumeId);
        return ResponseEntity.ok(analyticsService.getCompanies(userId, filter, q, sortBy, sortDir, page, size));
    }

    @GetMapping("/insights")
    @Operation(summary = "Deterministic personalized career insights from recorded candidate activity")
    public ResponseEntity<CareerInsightsResponse> insights(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(defaultValue = "30d") String range,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String employmentType,
            @RequestParam(required = false) String workMode,
            @RequestParam(required = false) UUID resumeId
    ) {
        UUID userId = principal.getId();
        CareerAnalyticsFilter filter = buildFilter(userId, range, from, to, company, role, location, employmentType, workMode, resumeId);
        return ResponseEntity.ok(analyticsService.getInsights(userId, filter));
    }

    private CareerAnalyticsFilter buildFilter(
            UUID userId,
            String range,
            LocalDate from,
            LocalDate to,
            String company,
            String role,
            String location,
            String employmentType,
            String workMode,
            UUID resumeId
    ) {
        ZoneId zone = analyticsService.resolveUserZone(userId);
        return CareerAnalyticsFilter.resolve(range, from, to, zone, company, role, location, employmentType, workMode, resumeId, LocalDate.now(zone));
    }
}
