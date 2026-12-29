package com.placementpilot.backend.notification.controller;

import com.placementpilot.backend.common.response.PageResponseDto;
import com.placementpilot.backend.notification.dto.NotificationDtos.MarkAllReadResponse;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceRequest;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationPreferenceResponse;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationResponse;
import com.placementpilot.backend.notification.dto.NotificationDtos.NotificationSummaryResponse;
import com.placementpilot.backend.notification.dto.NotificationDtos.ReconciliationResult;
import com.placementpilot.backend.notification.dto.NotificationDtos.UnreadCountResponse;
import com.placementpilot.backend.notification.service.NotificationOrchestrationService;
import com.placementpilot.backend.notification.service.NotificationPreferenceService;
import com.placementpilot.backend.notification.service.NotificationService;
import com.placementpilot.backend.user.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Authenticated candidate endpoints for notification preferences and in-app notifications.
 * User identity is derived strictly from the JWT principal.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications", description = "Notification preferences and in-app job match alerts")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {

    private final NotificationPreferenceService preferenceService;
    private final NotificationService notificationService;
    private final NotificationOrchestrationService orchestrationService;

    public NotificationController(
            NotificationPreferenceService preferenceService,
            NotificationService notificationService,
            NotificationOrchestrationService orchestrationService
    ) {
        this.preferenceService = preferenceService;
        this.notificationService = notificationService;
        this.orchestrationService = orchestrationService;
    }

    @GetMapping("/reconcile/preview")
    @Operation(summary = "Dry-run preview of existing qualified recommendations missing in-app notifications")
    public ResponseEntity<ReconciliationResult> previewReconcile(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(orchestrationService.reconcileForUser(principal.getId(), true));
    }

    @PostMapping("/reconcile")
    @Operation(summary = "Idempotently recover existing qualified recommendations into in-app notifications (never sends Gmail)")
    public ResponseEntity<ReconciliationResult> reconcile(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(orchestrationService.reconcileForUser(principal.getId(), false));
    }

    @GetMapping("/preferences")
    @Operation(summary = "Get notification channel, threshold, and quiet-hours preferences")
    public ResponseEntity<NotificationPreferenceResponse> getPreferences(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(preferenceService.getPreferences(principal.getId()));
    }

    @PutMapping("/preferences")
    @Operation(summary = "Update notification channel, threshold, timezone, and quiet-hours preferences")
    public ResponseEntity<NotificationPreferenceResponse> updatePreferences(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody NotificationPreferenceRequest request
    ) {
        return ResponseEntity.ok(preferenceService.updatePreferences(principal.getId(), request));
    }

    @GetMapping
    @Operation(summary = "List visible in-app notifications for the authenticated candidate")
    public ResponseEntity<PageResponseDto<NotificationResponse>> listNotifications(
            @AuthenticationPrincipal CustomUserDetails principal,
            @RequestParam(required = false) Boolean unreadOnly,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return ResponseEntity.ok(PageResponseDto.from(
                notificationService.listNotifications(principal.getId(), unreadOnly, category, q, pageable)));
    }

    @GetMapping("/summary")
    @Operation(summary = "Get real user-scoped notification briefing summary and top spotlight")
    public ResponseEntity<NotificationSummaryResponse> getSummary(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(notificationService.getSummary(principal.getId()));
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Get unread visible in-app notification count")
    public ResponseEntity<UnreadCountResponse> getUnreadCount(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(notificationService.getUnreadCount(principal.getId()));
    }

    @GetMapping("/{notificationId}")
    @Operation(summary = "Get a single owned visible in-app notification")
    public ResponseEntity<NotificationResponse> getNotification(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID notificationId
    ) {
        return ResponseEntity.ok(notificationService.getNotification(principal.getId(), notificationId));
    }

    @PatchMapping("/{notificationId}/read")
    @Operation(summary = "Mark an owned visible in-app notification as read (idempotent)")
    public ResponseEntity<NotificationResponse> markAsRead(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable UUID notificationId
    ) {
        return ResponseEntity.ok(notificationService.markAsRead(principal.getId(), notificationId));
    }

    @PatchMapping("/read-all")
    @Operation(summary = "Mark all owned visible in-app notifications as read (idempotent)")
    public ResponseEntity<MarkAllReadResponse> markAllAsRead(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(notificationService.markAllAsRead(principal.getId()));
    }
}
