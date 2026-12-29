# Task 1.17.11.5 — Final Gmail Scheduling & Automation Verification

**Status:** DONE (offline, H2 E2E controllable-clock, read-only local PostgreSQL & full suites verified; **real Gmail inbox delivery NOT RUN pending explicit approval**)
**Migrations:** `V1`–`V25` preserved unmodified (`migration = 25` confirmed live on local PostgreSQL `:5432`, read-only snapshot `2026-12-29T09:18:02Z`)

## 1. Confirmed Defects Fixed
1. **Schedule bypass removed (`GmailDigestDeliveryService.runScheduledPass`)**: Removed the `fallbackUsers` query that processed pending job emails when no scheduled candidates were due. Added atomic `NotificationPreferenceRepository.tryClaimScheduleSlot(userId, expectedVersion, now, nextExecutionAt)` guarded by `schedule_version`, `email_enabled = true`, `paused = false`, and `next_execution_at <= now`.
2. **Exclusive `delivery_route` enforcement**:
   - `NotificationOrchestrationService.prepareExternalChannel(...)` explicitly assigns `INSTANT` (`>= max(minMatchScore, instantMinMatchScore)` in `INSTANT`/`HYBRID`) vs `DIGEST` (remaining qualified matches in `HYBRID` and all matches in `DAILY_DIGEST`/`CUSTOM_SCHEDULE`). `DIGEST` rows remain `PENDING` (no indefinite `DEFERRED`).
   - `NotificationOrchestrationService.revalidatePendingDeliveries(...)` leaves `DIGEST` rows `PENDING` and `TRANSACTIONAL` rows untouched.
   - `NotificationDeliveryLogRepository.findClaimableDeliveriesByTypes(...)` filters `delivery_route IN ('INSTANT', 'TRANSACTIONAL')`; `findPendingJobAlertEmailDeliveriesForUser(...)` filters `delivery_route = 'DIGEST'`.
   - Added atomic SQL `tryClaimDeliveryByRoutes(...)` used by both `EmailDeliveryWorkerService` (`INSTANT`, `TRANSACTIONAL`) and `GmailDigestDeliveryService` (`DIGEST`).
   - `EmailDeliveryWorkerService` reroutes `HYBRID` overflow matches (below immediate threshold or after hitting `maxImmediatePerDay`) to `DIGEST`.
3. **Pause / Resume & Cancel preservation (`NotificationsPage.tsx`)**:
   - Pause/Resume toggles `paused` only, preserving `deliveryMode`, `selectedDays`, `deliveryTimes`, and `digestSize` (no longer resets to `HYBRID`). Displays `Paused` badge when paused.
   - Cancel restores `deliveryMode`, `selectedDays`, `deliveryTimes`, and `digestSize` from `savedPrefsSnapshot`.
   - `NotificationPreferenceService.updatePreferences(...)` recalculates `nextExecutionAt` on resume and clears it when paused.

## 2. Expected vs Observed E2E Scenario (`CustomScheduleEndToEndIntegrationTest`)
Config: `Asia/Kolkata`, Mon–Sat, `08:00` & `18:00`, `HYBRID`, immediate threshold `90%`, max immediate `2`, digest size `5`, quiet hours `22:00–07:00`, mocked Gmail provider.

| Time / Condition | Expected | Observed |
| --- | --- | --- |
| Mon `07:59 AM` | No scheduled email | `0` emails (`empty` pass) |
| Mon `08:00 AM` | 1 morning digest | `1` accepted digest (`3` openings) |
| Mon `08:01 AM` | No duplicate | `0` emails |
| Mon `11:00 AM` | No unscheduled digest | `0` emails |
| Mon `01:00 PM` | 1 exceptional immediate alert (`94%`) | `1` accepted `INSTANT` (`DIGEST` row untouched) |
| Mon `05:59 PM` | No evening digest | `0` emails |
| Mon `06:00 PM` | 1 evening digest with remaining new openings | `1` accepted digest (`2` new openings, `0` repeats) |
| Mon `06:01 PM` | No duplicate | `0` emails |
| Independent counters | `2` digests, `1` immediate | `countDistinctDigestsSentSince=2`, `countImmediateMessagesSentSince=1` |
| Mon `10:30 PM` | Quiet hours respected | `0` sent, `INSTANT` row `DEFERRED` |
| Sunday `08:00 AM` | No scheduled digest | `0` emails (skipped Sunday after Sat `18:00`) |
| Paused | No recommendation emails | `0` digest emails; `mode/days/times/size` preserved; `nextExecutionAt=null` |
| Transactional while paused | Still sends independently | `1` accepted login security email (`SENT`) |
| Resumed | Previous schedule restored | `paused=false`, `HYBRID`, `MON–SAT`, `08:00,18:00`, `digestSize=5`, `nextExecutionAt!=null` |
| Concurrent schedulers (2 threads) | Exactly 1 sends | `1` accepted (`1` thread claimed slot) |
| Empty digest slot | Suppressed | `0` emails (`NO_PENDING_DELIVERIES`) |
| Gmail disabled | Prevented | `0` emails |
| Ambiguous outcome (timeout) | `UNKNOWN_OUTCOME`, no blind retry | `UNKNOWN_OUTCOME` persisted |

## 3. Verification Results
- `mvn -f backend/pom.xml test` (with Byte Buddy agent): **`Tests run: 294, Failures: 0, Errors: 0, Skipped: 2`, `BUILD SUCCESS`, `04:00 min`, Exit `0`** (2 skips are opt-in `GmailLiveSmokeTest` & `GmailQueueSmokeTest`).
- `python -m pytest ai-service -v`: **`18 passed in 2.90s`, Exit `0`**.
- `node --experimental-strip-types --test` (all 8 files): **`40/40 passed in 757.0355 ms`, Exit `0`**.
- `npm --prefix frontend run build`: **`tsc --noEmit && vite build`, Exit `0`, `1.09s`** (`NotificationsPage-DnNI78vR.js 31.05 kB` / `8.39 kB` gzip).
- `.\scripts\start-jobpilot.ps1 -CheckOnly`: **`READY`, Exit `0`** (PostgreSQL `:5432`, AI `:8000` `HTTP 200` auth, API `:8080`, UI `:5173`).
- `.\scripts\check-jobpilot-coverage.ps1` (read-only): `migration=25`, `active_jobs=268`, `current_matches=68`, `qualified=56`, `linked_alerts=0`, `linked_emails=0`, `duplicate_alert_pairs=0`.

## 4. Controlled Single-Recipient Gmail Self-Send Procedure (NOT Executed)
Only run after explicit approval:
1. Confirm `GMAIL_RECIPIENT_ALLOWLIST` in `backend/.env` contains **only** your single verified email address (do not print `.env`).
2. Keep `DISCOVERY_SCHEDULER_ENABLED=false`, `AUTO_MATCHING_ENABLED=false`, `NOTIFICATIONS_ORCHESTRATION_ENABLED=false`.
3. Run the isolated opt-in smoke test (single message, no general queue processing, no persistent live automation):
   ```powershell
   mvn -f backend/pom.xml -Dtest=GmailLiveSmokeTest test -DGMAIL_LIVE_TEST_ENABLED=true
   ```
4. Confirm exactly one email arrives in the allowlisted inbox; ambiguous provider outcomes are recorded as `UNKNOWN_OUTCOME` and never auto-retried.
