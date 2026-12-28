# Task 1.17.6.1 Reliability Audit — Stabilization & Hardening

**Status:** `DONE` (Implemented & Automated Suites Verified; Live Connected Browser Walkthrough Pending Restart of User-Managed FastAPI/API Processes)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V23` (zero schema changes)  
**New Dependencies:** None

---

## 1. Confirmed Defects & Permanent Fixes

### A. Launcher `-CheckOnly` / `-Status` False-Success Exit Code
- **Defect:** `scripts/start-jobpilot.ps1 -CheckOnly` and `-Status` exited `0` even when FastAPI `/internal/v1/health/auth` returned `HTTP 503` (`SERVICE_KEY_NOT_CONFIGURED`).
- **Fix:** `Show-StatusReport` now returns a structured health object; `-CheckOnly` and `-Status` exit with code **`2`** whenever PostgreSQL is unreachable or any service fails health/authentication. Confirmed live: `EXIT_CODE=2` against running FastAPI PID `30940`.

### B. Cross-Page Saved-Job Desynchronization
- **Defect:** `DiscoverJobsPage.tsx` and `RecommendedJobsPage.tsx` maintained local `savedIds` sets instead of reading from `SavedJobsContext.tsx`.
- **Fix:** Wired both pages directly to `useSavedJobs()` and hydrated visible job bookmark states via bounded bulk lookup `GET /api/v1/saved-jobs/status?jobIds=...` (max 100 UUIDs per request, zero N+1, strict ownership).

### C. Concurrent Optimistic Rollback Overwriting Unrelated Saves
- **Defect:** Previously `SavedJobsContext.tsx` restored the entire previous `savedItems` array when any single save/unsave failed — meaning if Job A failed after Job B succeeded, Job B disappeared from the UI.
- **Fix:** Rewrote `SavedJobsContext.tsx` to perform **strictly per-job rollback** scoped only to the failing `jobId`, added a monotonic `generationRef` guard preventing stale previous-session responses from corrupting a new user's state, and removed all whole-array rollback snapshots.

### D. `savedJobsApi.list(200)` Pagination Limitation
- **Defect:** Fetching only the first 200 saved jobs truncated collections beyond 200 records.
- **Fix:**
  - Extended `SavedJobRepository` (`JpaSpecificationExecutor`, `findSavedJobIdsIn`), `SavedJobService`, and `SavedJobController` with server-side `q`, `status`, `applied`, `sortBy`, bounded `page`/`size` (`≤ 100`), and `GET /api/v1/saved-jobs/status` (≤ 100 UUIDs).
  - Updated `SavedJobsPage.tsx` to use true server-side pagination (`PAGE_SIZE = 12`, `Pagination` control, global `totalElements`, debounced search, automatic step-back when removing the final item on a page).
  - Added `SavedJobPaginationAndStatusIntegrationTest` verifying **0, 100, and 500** synthetic saved jobs across 5 pages with zero duplicates, zero missing records, `EXPIRED` server filtering, cross-user ownership isolation, and max-100 bulk-lookup enforcement.

---

## 2. Verification Matrix
- **`scripts/start-jobpilot.ps1 -CheckOnly`:** **`EXIT_CODE=2`** (correctly detected PID `30940` `HTTP 503` while validating config & PostgreSQL) (`LIVE LOCAL VERIFIED`)
- **AI Service (`python -m pytest ai-service -v`):** **`17 passed in 3.90s`** (`UNIT TEST VERIFIED`)
- **Frontend Build (`npm --prefix frontend run build`):** **`built in 3.65s`** — CSS `32.23 kB`, JS `396.35 kB` (`BUILD VERIFIED`)
- **Backend Maven Suite (`mvn -f backend/pom.xml test`):** **`Tests run: 208, Failures: 0, Errors: 0, Skipped: 2`** (`BUILD SUCCESS`, `03:25 min`, including `SavedJobPaginationAndStatusIntegrationTest` with 500 synthetic saved jobs) (`INTEGRATION VERIFIED`)
- **Live Browser Walkthrough & Screenshots:** `PENDING USER EXECUTION` — blocked in current session until existing user-managed FastAPI PID `30940` / API PID `29468` are restarted with shared `AI_SERVICE_API_KEY` via `.\scripts\start-jobpilot.ps1`.
