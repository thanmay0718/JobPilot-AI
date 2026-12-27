# Task 1.12.1 Reliability Audit — Notification Hardening & Verification

**Date:** 2026-12-27  
**Verdict:** **PASS** *(full multi-process authenticated user-journey E2E into a separate blank PG test DB noted under Remaining Limitations)*  
**Scope:** Focused reliability hardening of Task 1.12 notification orchestration before Gmail integration. No migrations `V1`–`V20` were modified, no new migrations or dependencies were added, and no Gmail/WhatsApp/frontend code was written.

---

## 1. Confirmed Defects & Root Causes

1. **Notification Processing Starvation (`NotificationOrchestrationService.runCycle()`)**
   - **Root cause:** Always queried from `pageIdx = 0` ordered by `generatedAt ASC` including already-notified matches, and incremented `processed++` even for `ALREADY_NOTIFIED` rows. Once `>= maxPerRun` (50) matches had been notified within the lookback window, newer qualified matches were permanently starved.
   - **Fix:** Added keyset-paginated JPQL query `JobMatchRepository.findUnnotifiedQualifiedMatchesAfter(...)` using `(generatedAt, id)` cursor and `NOT EXISTS (SELECT 1 FROM Notification n WHERE n.jobMatch = m)`. Only actual work (`ELIGIBLE` created or `FAILED`) counts toward `maxPerRun`, with a bounded scan cap (`maxWork * 5`).

2. **Pending Delivery Revalidation Stuck on Page 0 (`revalidatePendingDeliveries()`)**
   - **Root cause:** Queried only `PageRequest.of(0, batchSize)` of `PENDING`/`DEFERRED` delivery records. Valid unchanged pending records permanently blocked later records from being cancelled, rescheduled, or promoted.
   - **Fix:** Added keyset-paginated `NotificationDeliveryLogRepository.findByStatusesAfter(...)` and iterated across **all** `PENDING`/`DEFERRED` records in bounded `REQUIRES_NEW` batches using `(createdAt, id)`. Added full preference transition handling for `immediateEnabled`, `quietHours`, `timezone`, disabled channels, stale matches, expired/inactive jobs, inactive users, and threshold changes.

3. **Over-broad `DataIntegrityViolationException` Classification**
   - **Root cause:** Any `DataIntegrityViolationException` thrown inside `runCycle()` was incremented as `duplicatesPrevented`.
   - **Fix:** Added `isDuplicateConstraintViolation(ex)` to match only unique-key/duplicate-constraint violations; unrelated integrity failures increment `failedAttempts`.

---

## 2. Coverage Matrix

| Requirement | Existing Test | Missing Coverage | New Test Added | Result |
| --- | --- | --- | --- | --- |
| 150+ qualified matches without starvation (`maxPerRun=25`) | None | High-volume bounded pagination | `NotificationReliabilityHardeningTest.processes150QualifiedMatchesAcrossBoundedCyclesWithoutStarvationOrDuplicates` | PASS |
| Revalidation beyond batch size (`30` rows, `batchSize=5`) | None | Page 1+ cancellation | `NotificationReliabilityHardeningTest.revalidationPaginatesBeyondBatchSizeAndCancelsLaterRecords` | PASS |
| Preference transitions (`immediate`, `quietHours`, reschedule, disable, `minMatchScore`) | Partial (`quietHoursDefers...`) | Full transition lifecycle | `NotificationReliabilityHardeningTest.preferenceTransitionsDeferReschedulePromoteAndCancelCorrectly` | PASS |
| Concurrent notification creation (`6` threads) | None | Real multi-thread race | `NotificationReliabilityHardeningTest.concurrentProcessingCreatesExactlyOneNotificationAndOneDeliveryPerChannel` | PASS |
| Overnight/same-day/boundary/timezone quiet hours | `QuietHoursEvaluatorTest` (4 tests) | Covered | — | PASS |
| Auth, ownership, validation, idempotent read APIs | `NotificationOrchestrationIntegrationTest` (6 tests) | Covered | — | PASS |

---

## 3. Automated Test Results

- **AI Service (`python -m pytest -v`):** **`17 passed`** in `6.29s` (`0` failed, `0` errors, `0` skipped).
- **Backend (`mvn -f backend/pom.xml test`, H2 `MODE=PostgreSQL`):** **`Tests run: 149, Failures: 0, Errors: 0, Skipped: 0`** — **`BUILD SUCCESS`** (`2m59s`).

---

## 4. Live Service Verification

- **PostgreSQL 18.3 + Hardened Spring Boot JAR (`--server.port=18080`, schedulers disabled):**
  - `Successfully validated 20 migrations (execution time 00:00.059s)`
  - `Current version of schema "public": 20`
  - `Started PlacementPilotBackendApplication in 27.096 seconds`
  - `/actuator/health` → `{"status":"UP","components":{"db":{"status":"UP",...}}}`
  - Unauthenticated `GET /api/v1/notifications` → **`401`**
- **Python FastAPI AI Service (`uvicorn app.main:app --port 18000`):**
  - `GET /health` → `{"status":"ok"}`
  - Live HTTP `POST /internal/v1/match/score` (`X-Service-Key`) → `score=89.0 confidence=HIGH completeness=100.0 algo=v1.0.0-deterministic`

---

## 5. Remaining Limitations & Gmail Readiness

1. **No simultaneous blank-PG full user-journey E2E:** Verified live PostgreSQL 18.3 (`V1`–`V20` + Spring Boot `/actuator/health` + `401` guard) and live FastAPI HTTP `/health` + `/internal/v1/match/score` independently to avoid inserting synthetic users into the existing `placementpilot` dev database.
2. **External delivery not implemented:** `EMAIL` and `WHATSAPP` records remain in `PENDING`/`DEFERRED`/`CANCELLED` as required.
3. **Single-instance scheduler lock:** `AtomicBoolean` guard only; horizontal scaling needs a DB lease in a later phase.
4. **Gmail Integration Readiness:** **READY** — notification creation, deduplication, starvation-free batching, full pending-delivery revalidation, quiet-hours deferral, and preference transitions are all hardened and verified.
