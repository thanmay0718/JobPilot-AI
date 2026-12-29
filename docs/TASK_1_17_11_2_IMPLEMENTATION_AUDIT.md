# Task 1.17.11.2 — Complete Notification Automation & Digest Delivery Audit

## Confirmed Live Root Cause of Empty Notifications Page
Read-only PostgreSQL audit (`2026-12-29`):
- `active_jobs = 268`, `latest_matches = 68`, `qualified_matches = 56`, `below_threshold = 1`, `stale_matches = 0`.
- `qualified_without_notif = 56`, `notifications_total = 0`, `notifications_visible = 0`.
- `email_pending = 0`, `email_failed = 0`, `email_cancelled = 0`, `email_sent = 0`.
- Effective automation flags: `AUTO_MATCHING_ENABLED=false`, `NOTIFICATIONS_ORCHESTRATION_ENABLED=false`, `GMAIL_ENABLED=false`, `GMAIL_JOB_ALERTS_ENABLED=false`.

## Confirmed Implementation Gaps Fixed
1. **Production Digest Scheduler (`GmailDigestScheduler.java`):** Wired `GmailDigestDeliveryService.runScheduledPass(...)` to a gated `@Scheduled` component (`app.notifications.gmail.enabled=true` & `app.notifications.gmail.job-alert-email-enabled=true`).
2. **Distinct-Message Daily Cap & SQL Score-Desc Ranking:**
   - Added `countDistinctSentMessagesSince(...)` (`COUNT(DISTINCT d.providerMessageId)`) in `NotificationDeliveryLogRepository` so a 5-opening digest counts as **1** email, not 5.
   - Ordered `findPendingJobAlertEmailDeliveriesForUser(...)` by `m.matchScore DESC, d.createdAt DESC, d.id ASC` in SQL.
   - Enforced `digestHourLocal` in the user's IANA timezone (`DIGEST_NOT_DUE`).
   - Added atomic `tryClaimDelivery(...)` and pre-dispatch revalidation (status, expiration, staleness, threshold, URL) inside `GmailDigestDeliveryService`.
3. **Existing Recommendation Recovery (In-App Only):**
   - Added `NotificationOrchestrationService.reconcileForUser(userId, dryRun)` + `GET /api/v1/notifications/reconcile/preview` + `POST /api/v1/notifications/reconcile`.
   - Strictly recovers in-app notifications only; never floods Gmail.
4. **Smart Grouping & Accurate Empty States in `NotificationsPage.tsx`:**
   - Wired `clusterNotificationsInBucket()` directly into the rendered feed with expand/collapse company clusters, unread counts, and isolated security events.
   - Added `autoMatchingEnabled`, `orchestrationEnabled`, `qualifiedMatchesWithoutNotification`, `digestHourLocal`, `maxOpeningsPerDigest`, and `maxImmediatePerDay` to `NotificationSummaryResponse`.
   - Replaced generic empty state with condition-specific guidance and a **Sync notifications** action.
   - Added **Automation & server delivery status** card to Preferences.
5. **Safe Launcher Mode (`scripts/start-jobpilot.ps1`):**
   - Added `-NotificationDryRun` (orchestration ON, Gmail enabled + dry-run ON, discovery OFF, zero real emails).

## Safety Verification
- **Real Gmail messages sent:** `0`
- **WhatsApp messages sent:** `0`
- **Previously applied Flyway migrations (`V1`–`V24`), `.env`, credentials, allowlists:** untouched.
- **New dependencies / commits / pushes:** `0`.
