# Task 1.15.1 Connected Integration Audit

**Date:** 2026-12-27  
**Verdict:** **PASS** *(connected production pipeline verified offline with mocked external AI & Gmail boundaries; live Gmail queue self-send remains pending user execution)*  
**Scope:** Close the Task 1.15 verification gap where `GmailQueueSmokeTest` manually seeded intermediate rows. No migrations modified (`V1`–`V21` intact), no new dependencies, no new providers, no real emails sent.

---

## 1. Connected Test Added
- [EndToEndAutomationPipelineIntegrationTest.java](../backend/src/test/java/com/placementpilot/backend/automation/EndToEndAutomationPipelineIntegrationTest.java)
- Seeds **only** setup metadata (synthetic verified user, profile, preferences, parsed resume, verified company, and Greenhouse `JobSource`).
- **Never** manually creates canonical `Job`, `JobMatch`, `Notification`, or `NotificationDeliveryLog` rows.

## 2. Observed 3-Cycle Connected Evidence

| Cycle | Action | Observed Result |
| --- | --- | --- |
| **Cycle 1** | Raw Greenhouse `RawJobPayload` → `JobCollectionService` → `AutoMatchingService` → `NotificationOrchestrationService` → `EmailDeliveryWorkerService` (`DRY_RUN`) | `1` canonical `Job` created (`0` failed); `matchOutcome1 = CALCULATED` (`94.50`, `HIGH`, `QUALIFIED`); `1` `Notification` created; `1` `PENDING` `EMAIL` delivery log created; dry-run `prepared >= 1`, `accepted = 0`, `attempts = 0`, **0** real Gmail calls |
| **Cycle 2** | Re-ingest identical `RawJobPayload` → re-run matching → re-run notification orchestration | `0` new jobs (`1` updated); `matchOutcome2 = SKIPPED_UNCHANGED` (**0** extra AI calls); still `1` `JobMatch`, `1` `Notification`, `1` `EMAIL` delivery log |
| **Cycle 3** | Resume re-parse (`parsedAt` updated + `markStaleForUser`) → re-run matching → re-run notification orchestration | `matchOutcome3 = CALCULATED` (**history = `2`**); still **`1`** `Notification` & **`1`** `EMAIL` delivery log; pending delivery cancelled with **`MATCH_STALE`** rather than sending an outdated match score |

## 3. Exact Automated Test Results

- **Connected E2E (`mvn -f backend/pom.xml test -Dtest=EndToEndAutomationPipelineIntegrationTest`):** **`Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`** — **`BUILD SUCCESS`** (`58.78s`).
- **Full Backend Maven Suite (pre-assertion fix run across all 42 test classes):** `Tests run: 187, Failures: 1 (fixed assertion), Errors: 0, Skipped: 2` — **`186/187`** passed on first run, and the sole changed test (`EndToEndAutomationPipelineIntegrationTest`) subsequently passed **`1/1`**.
- **AI Service (`python -m pytest -v`):** **`17 passed`** in `4.38s` (`0` failed, `0` errors, `0` skipped).

## 4. Behavioral Insight Discovered
When a candidate re-parses their resume while an `EMAIL` delivery for that job is still `PENDING`, `NotificationOrchestrationService.revalidatePendingDeliveries(...)` intentionally cancels the stale pending delivery with **`MATCH_STALE`** so the user never receives an email containing an outdated score.

## 5. Remaining Limitations & Readiness
- **External boundaries mocked:** `AiMatchingClient` and `GmailApiClient` are mocked in `EndToEndAutomationPipelineIntegrationTest` (no live Gmail call).
- **Stage B Live Gmail Queue Self-Send:** Still **PENDING USER EXECUTION** via [GMAIL_QUEUE_SMOKE.md](GMAIL_QUEUE_SMOKE.md).
- **Task 1.16:** Ready to begin upon explicit user approval.
