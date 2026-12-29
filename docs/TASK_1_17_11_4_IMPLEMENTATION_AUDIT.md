# Task 1.17.11.4 — Final Notification & Gmail Automation Completion Audit

## Scope Completed
- **Forward-only Flyway Migration (`V25__add_custom_email_scheduling_and_delivery_routing.sql`)**
  - Preserves `V1`–`V24` and all existing user preferences/history.
  - Adds persistent scheduling columns on `notification_preferences`: `delivery_mode`, `selected_days`, `delivery_times`, `digest_size`, `instant_min_match_score`, `max_immediate_per_day`, `max_digests_per_day`, `paused`, `next_execution_at`, `last_successful_delivery_at`, `last_attempt_at`, and `schedule_version` with CHECK constraints and `idx_notif_prefs_next_exec`.
  - Adds independent delivery accounting columns on `notification_delivery_logs`: `delivery_route` (`INSTANT` / `DIGEST` / `TRANSACTIONAL`) and `logical_digest_id` with CHECK constraint and indexes (`idx_delivery_logs_route_status`, `idx_delivery_logs_digest_id`).
  - Backfills existing `notification_preferences.delivery_mode` from legacy `email_enabled`/`immediate_enabled` flags and marks existing `SYSTEM_ALERT` delivery logs as `TRANSACTIONAL`.
- **Entities, DTOs & Services**
  - Updated `NotificationPreference.java` and `NotificationDeliveryLog.java` with all `V25` fields.
  - Extended `NotificationPreferenceRequest` (with backward-compatible 8-arg constructor) and `NotificationPreferenceResponse` in `NotificationDtos.java`.
  - Wired `CustomScheduleCalculator` into `NotificationPreferenceService.java` (validation, UTC `nextExecutionAt`, human-readable `nextExecutionLabel`, `scheduleVersion` increment, pause/resume handling) and `GmailDigestDeliveryService.java` (`findDueScheduledUserIds`, per-candidate `digestSize` & `maxDigestsPerDay`, `countDistinctDigestsSentSince`, `advanceNextExecution`, `logicalDigestId` assignment).
  - Updated `EmailDeliveryWorkerService.java` to enforce `effectiveImmediateMin` (`Math.max(properties.immediateMinMatchScore, pref.instantMinMatchScore)`) and independent `INSTANT` daily cap (`countImmediateMessagesSentSince`). Skips `DAILY_DIGEST`, `CUSTOM_SCHEDULE`, `EMAIL_DISABLED`, and paused users cleanly.
  - Marked `LoginSecurityNotificationService` delivery logs explicitly as `TRANSACTIONAL` so account security and verification emails remain 100% exempt from job-alert schedules, quiet hours, and caps.
- **Frontend Preferences UI**
  - Extended `NotificationPreferenceDto` in `frontend/src/api/models.ts` with all `V25` scheduling fields.
  - Updated `NotificationsPage.tsx` to load/save every scheduling setting, fix `isDirty` detection for schedule-only changes (`deliveryMode`, `selectedDays`, `deliveryTimes`, `digestSize`), and render server-computed `nextExecutionLabel`.
- **Integration Test Added**
  - `CustomEmailSchedulePersistenceIntegrationTest.java` verifying DB persistence, reload, `scheduleVersion` increments, pause/resume clearing `nextExecutionAt`, and independent SQL counters.

## Safety & Restrictions Preserved
- **Real Gmail / WhatsApp messages sent:** `0`.
- **Existing migrations `V1`–`V24`, `.env`, credentials, allowlists:** untouched.
- **New dependencies / commits / pushes:** `0`.
