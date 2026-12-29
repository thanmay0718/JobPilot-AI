# Task 1.17.11.3 — Custom Email Scheduling & Delivery Reliability Audit

## Confirmed Defects Fixed (Zero Migrations Modified)
1. **A1–A3 (Competing workers, unused immediate threshold & cap):**
   - `EmailDeliveryWorkerService.prepareAndValidate(...)` now strictly enforces `Math.max(minScore, properties.getImmediateMinMatchScore())` (default `90%`) and `properties.getMaxImmediatePerDay()` (default `2`) for `JOB_MATCH_ALERT` emails only.
   - Alerts below the immediate threshold or above the daily immediate cap are deferred cleanly to the digest pipeline instead of being sent immediately.
   - `SYSTEM_ALERT` (login security) and email verification remain 100% exempt.
2. **A4 (Digest-only `DEFERRED` rows dropped):**
   - Updated `NotificationDeliveryLogRepository.findPendingJobAlertEmailDeliveriesForUser(...)`, `findUserIdsWithPendingJobAlertEmails(...)`, and `tryClaimDelivery(...)` to include `DEFERRED` rows whose `scheduledFor` is null or due (`<= now`).
3. **Custom Scheduling Engine:**
   - Added [CustomScheduleCalculator.java](../backend/src/main/java/com/placementpilot/backend/notification/service/CustomScheduleCalculator.java) (5 modes, day presets, max 2 distinct slots/day, deterministic DST spring-forward/fall-back handling, quiet-hours conflict detection, injectable `Clock`, human-readable next-delivery labels).
   - Added [CustomScheduleCalculatorTest.java](../backend/src/test/java/com/placementpilot/backend/notification/CustomScheduleCalculatorTest.java).
4. **Frontend Preferences Redesign:**
   - Added [scheduleUtils.ts](../frontend/src/features/notifications/scheduleUtils.ts) & [scheduleUtils.test.mjs](../frontend/tests/scheduleUtils.test.mjs).
   - Upgraded `NotificationsPage.tsx` Preferences with **Delivery Mode selector**, **day chips & presets**, **multi-slot delivery time picker**, **recommendations per email (`Top 3` / `Top 5` / `Top 10`)**, **live schedule preview**, **quiet-hours conflict warning**, and **Pause / Resume job emails**.

## Note on Full Persistent Custom Schedule Columns
Per the no-unapproved-migration restriction (`V1`–`V24` intact), custom day/time slot persistence beyond the existing `notification_preferences` columns (`timezone`, `email_enabled`, `in_app_enabled`, `immediate_enabled`, `min_match_score`, `quiet_hours_start`, `quiet_hours_end`) can be added in a future approved forward-only `V25`/`V26` migration.

## Safety Verification
- **Real Gmail / WhatsApp messages sent:** `0`.
- **Existing `V1`–`V24` migrations, `.env`, credentials, allowlists:** untouched.
- **New dependencies / commits / pushes:** `0`.
