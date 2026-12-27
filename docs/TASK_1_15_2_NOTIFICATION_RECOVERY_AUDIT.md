# Task 1.15.2 Notification Recovery Audit

**Date:** 2026-12-27  
**Verdict:** **PASS** *(fresh full backend Maven suite & AI pytest suite green; live Gmail queue self-send remains pending user execution)*  
**Scope:** Fix silent loss of unsent notifications when a candidate re-parses their resume and replaces a stale match with a fresh qualified match. Zero schema changes (`V1`–`V21` untouched), zero new dependencies, no new providers, no real emails sent.

---

## 1. Root Cause Confirmed

1. Cycle 1 created `Notification` (`idempotency_key = JOB_MATCH_ALERT:<userId>:<jobId>`, linked to `match1`) and an `EMAIL` delivery log (`PENDING`, `attemptCount = 0`, `submissionStartedAt = null`, `providerMessageId = null`).
2. When the candidate re-parsed their resume before Cycle 1's email was submitted:
   - `match1` became `is_stale = true` and `match2` (`QUALIFIED`) was persisted as `is_latest = true`.
   - `revalidatePendingDeliveries()` cancelled the unsent delivery with `CANCELLED` / `MATCH_STALE` (correctly preventing stale content from being sent).
   - `processMatch(match2.getId())` then returned `ALREADY_NOTIFIED` because the canonical idempotency key already existed—permanently dropping the eligible alert even though **zero** emails were ever attempted or sent.

## 2. Solution Implemented (Fail-Closed & Atomic)

- **`NotificationDeliveryLogRepository.tryRecoverUnsentDelivery(...)`**: Atomic conditional JPQL `UPDATE` that recovers/refreshes a delivery row **only** when:
  - `attemptCount = 0` AND `submissionStartedAt IS NULL` AND `sentAt IS NULL` AND `providerMessageId IS NULL` AND `lockedAt IS NULL` AND `lockedBy IS NULL`
  - AND `deliveryStatus` is `PENDING`, `DEFERRED`, or `CANCELLED` with `cancelledReason = 'MATCH_STALE'`.
- **`NotificationOrchestrationService.tryRecoverExistingNotification(...)`**:
  - Invoked only when a fresh `ACTIVE`, latest, non-stale, `QUALIFIED` match hits `ALREADY_NOTIFIED`.
  - Fails closed (returns `ALREADY_NOTIFIED`, leaves payload & delivery untouched) if **any** delivery row is `SENT`, `PROCESSING`, `UNKNOWN_OUTCOME`, `DEAD_LETTER`, or has attempt/submission/provider evidence, or was cancelled for a non-stale reason (e.g., `CHANNEL_DISABLED`).
  - Refreshes the existing `Notification`'s `jobMatch`, `title`, `body`, and `payloadJson` with the latest qualified match while preserving its `id`, `idempotencyKey`, and `read`/`readAt` state.
  - Respects current user preferences (`enabledChannels`, `immediateEnabled`, and `Asia/Kolkata` quiet hours).

## 3. Before / After Behavior Matrix

| Scenario | Before 1.15.2 | After 1.15.2 |
| --- | --- | --- |
| `PENDING` / `MATCH_STALE`-cancelled unsent delivery + fresh qualified match | Permanently dropped (`ALREADY_NOTIFIED`) | Safely recovered & refreshed (same `Notification` ID, 1 delivery log, `read`/`readAt` preserved) |
| Quiet hours during recovery | Dropped | Recovered as `DEFERRED` with `scheduled_for` UTC |
| `SENT` email + resume re-parse | Untouched (`ALREADY_NOTIFIED`) | Untouched (`SENT`, `provider_message_id`, `attemptCount=1` preserved) |
| `UNKNOWN_OUTCOME` / `PROCESSING` | Untouched | Fail closed — untouched |
| Non-stale cancellation (`CHANNEL_DISABLED`, etc.) | Untouched | Fail closed — untouched |

## 4. Fresh Verification Results

- **Full Backend Maven Suite (`mvn -f backend/pom.xml test`, H2 `MODE=PostgreSQL`):** **`Tests run: 190, Failures: 0, Errors: 0, Skipped: 2`** — **`BUILD SUCCESS`** (`3m14s`).
  - Includes new `NotificationRecoveryIntegrationTest` (`3` tests) covering `MATCH_STALE` recovery + HTML/plain-text refresh + `read`/`readAt` preservation, fail-closed checks for `SENT`/`UNKNOWN_OUTCOME`/`PROCESSING`/`CHANNEL_DISABLED`, and quiet-hours deferral on recovery.
  - Includes updated 5-cycle `EndToEndAutomationPipelineIntegrationTest`: Cycle 1 (raw payload → `94.50%` → dry-run), Cycle 2 (repeat → `SKIPPED_UNCHANGED`), Cycle 3–4 (resume re-parse → `96%` missing `Kubernetes` → safe recovery → dry-run `0` real emails), Cycle 5 (mocked Gmail `ACCEPTED` → `SENT` → 3rd resume update → **never** resent, `attemptCount=1`).
  - Includes updated `NotificationOrchestrationIntegrationTest.qualifiedMatchCreatesNotificationAndRespectsChannelsAndPreventsDuplicatesOnRescore` asserting recovery of unsent `PENDING` notification without duplicates.
- **AI Service (`python -m pytest -v`):** **`17 passed`** in `3.33s` (`0` failed, `0` errors, `0` skipped).
- **Stage B Live Gmail Queue Self-Send (`GmailQueueSmokeTest#liveSelfSend`):** **PENDING USER EXECUTION** via [GMAIL_QUEUE_SMOKE.md](GMAIL_QUEUE_SMOKE.md).

## 5. Readiness for Task 1.16
**READY** to proceed to Task 1.16 upon explicit user approval.
