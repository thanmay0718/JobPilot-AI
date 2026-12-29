# Task 1.17.11.6 — Controlled Real-World Automation & Final Product Verification

**Status:** All authorized offline/read-only verification completed. **Real-account rematching, in-app notification sync, and single live Gmail send are awaiting explicit user approval.**
**Database Snapshot (Read-Only):** `2026-12-29T09:44:06Z` | `migration = 25` | `V1`–`V25` preserved unmodified.

## 1. Live System & Read-Only Database Audit
- `.\scripts\start-jobpilot.ps1 -CheckOnly` / `-Status`: **`READY`** (PostgreSQL `:5432`, FastAPI `:8000` auth `HTTP 200`, Spring Boot `:8080`, React Vite `:5173`).
- Effective flags (all safe/off): `DISCOVERY_SCHEDULER_ENABLED=False`, `AUTO_MATCHING_ENABLED=False`, `NOTIFICATIONS_ORCHESTRATION_ENABLED=False`, `GMAIL_ENABLED=False`, `GMAIL_JOB_ALERTS_ENABLED=False`, `GMAIL_DRY_RUN=False`.
- Current PostgreSQL counts:
  - `active_jobs = 268` | `latest_matches = 68` | `qualified_matches = 56` | `below_threshold = 1` | `insufficient_data = 11` | `stale_matches = 0`
  - `notifications_total = 0` | `qualified_without_notif = 56`
  - `email_deliveries_pending = 0` | `email_deliveries_sent = 0` | `email_deliveries_failed = 0` | `primary_resumes_parsed = 3`

### Critical Finding — Legacy 56 Qualified Matches Must NOT Be Synced Before Rematching
Top 5 currently stored `QUALIFIED` rows in PostgreSQL were generated before Task `1.17.10.4.2` (`RoleClassificationService` + `CandidateEligibilityEvaluator`):
1. `Glean` — `Manager, AI Outcomes Leads (Retail & CPG)` (`100.00%`)
2. `Glean` — `Forward Deployed Product Manager, Financial Services` (`100.00%`)
3. `Glean` — `Enterprise Account Executive` (`100.00%`)
4. `Glean` — `Strategic Federal Account Executive, SLED` (`100.00%`)
5. `Glean` — `Strategic Account Executive` (`100.00%`)

Genuine active SWE openings available for rematching include:
- `Sarvam AI` — `Full Stack Engineer, Kivi` (`https://jobs.ashbyhq.com/sarvam/ea60e03a-dc05-4fe3-818e-f94f98404e19`)
- `Glean` — `Software Engineer, Backend` (`https://job-boards.greenhouse.io/gleanwork/jobs/4006731005`)
- `Glean` — `Software Engineer, APIs & Context Platform` (`https://job-boards.greenhouse.io/gleanwork/jobs/4696752005`)
- `Headout` — `Software Engineer in Test` (`1–3 yrs`, `https://jobs.ashbyhq.com/headout/575a9f45-486b-4368-a69c-aab596733817`)

## 2. Full Production Workflow Evidence (`FullProductionPipelineScheduleIntegrationTest`)
Zero manual `Notification`, `NotificationDeliveryLog`, `deliveryRoute`, or `nextExecutionAt` overrides:
1. Raw provider payloads (`Java Backend Engineer`, `Software Engineer`) → `JobCollectionService.processSuccessfulFetch(...)` (`2` created, `0` failed).
2. `AutoMatchingService.evaluatePair(...)` → `95.00% QUALIFIED` & `84.00% QUALIFIED`.
3. `NotificationPreferenceService.updatePreferences(...)` → real saved `HYBRID` schedule (`Asia/Kolkata`, Mon–Sat, `08:00`/`18:00`, quiet hours `22:00–07:00`).
4. `NotificationOrchestrationService.runCycle(...)` → automatic routing (`95%` → `INSTANT`, `84%` → `DIGEST`, both `PENDING`).
5. Early pass (`computedNextSlot - 60s`) → `0` emails.
6. `EmailDeliveryWorkerService.runCycle(...)` → accepted **only** `INSTANT` (`SENT`); `DIGEST` untouched (`PENDING`).
7. `GmailDigestDeliveryService.runScheduledPass(computedNextSlot)` → `1` accepted digest (`logicalDigestId != null`).
8. Re-run (`computedNextSlot + 60s` + re-orchestration) → `0` duplicates (`total = 2`).

## 3. Corrected `GmailLiveSmokeTest` Command (Synthetic Connectivity Only)
The previous report documented `-DGMAIL_LIVE_TEST_ENABLED=true`, which was inaccurate. The actual `GmailLiveSmokeTest.java` guard requires:
```powershell
mvn -f backend/pom.xml test "-Dtest=GmailLiveSmokeTest#sendOneLive" "-Djobpilot.gmail.smoke=send-one"
```
With session env vars `GMAIL_CLIENT_ID`, `GMAIL_CLIENT_SECRET`, `GMAIL_REFRESH_TOKEN`, `GMAIL_SENDER_ADDRESS`, `GMAIL_SMOKE_RECIPIENT`, and `CI` unset. Note: this sends a **synthetic connectivity test** only, **not** a personalized job recommendation.

## 4. Test Results
- `python -m pytest ai-service -v`: **`18 passed in 3.08s`, Exit `0`**.
- `node --experimental-strip-types --test` (8 files): **`40/40 passed in 895.2606 ms`, Exit `0`**.
- `npm --prefix frontend run build`: **`tsc --noEmit && vite build`, Exit `0`, `3.90s`** (`NotificationsPage-DnNI78vR.js 31.05 kB` / `8.39 kB` gzip).
- `.\scripts\start-jobpilot.ps1 -CheckOnly` & `git diff --check`: **`READY`, Exit `0`**.
- Backend Maven suite:
  - Full run (`task-775`): `295` tests, `294` passed, `1` cross-test H2 isolation failure (`CustomScheduleEndToEndIntegrationTest` saw synthetic user left unpaused by `FullProductionPipelineScheduleIntegrationTest`), `2` skipped (opt-in Gmail smoke tests).
  - Fixed `tearDown()` in `FullProductionPipelineScheduleIntegrationTest` (pauses & clears `nextExecutionAt` on its synthetic user).
  - Targeted rerun (`task-787`): `FullProductionPipelineScheduleIntegrationTest,CustomScheduleEndToEndIntegrationTest` → **`Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, `01:17 min`, Exit `0`**.

## 5. Pending Explicit Approvals (Not Executed)
1. **Real-account rematching + in-app notification sync** (recommended **before** any notification sync so legacy non-engineering Glean `100%` matches are replaced cleanly).
2. **Single personalized live Gmail send** to the verified allowlisted account using one genuine post-rematch qualified SWE recommendation and the production renderer (zero general queue activation, zero historical backlog).
3. **Authenticated browser UI walkthrough** (requires user session login on `http://localhost:5173/notifications`).
