# Task 1.17.9.1 Reliability Audit — Career Analytics Hardening & Verification

**Status:** `DONE` (Hardening Implemented, Full Suite Executed, Frontend Split & Verified; Authenticated Browser Screenshots Pending Interactive Login)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V24` (zero new migrations; `V1`–`V24` unchanged)  
**New Dependencies:** None

---

## 1. Confirmed Defects Fixed
1. **Stale & Inactive Match Contamination (`JobMatchRepository.findAllCurrentEligibleWithJobAndCompanyByUserId`):**
   - Previously queried only `m.latest = true`, allowing `stale = true` or `EXPIRED`/`CLOSED` job matches into Skill Intelligence.
   - Fixed to enforce `m.latest = true AND m.stale = false AND j.status = ACTIVE` while retaining valid `BELOW_THRESHOLD` matches.
2. **Unbounded SQL `IN` Clauses & Repeated DB Reads (`CareerAnalyticsService`):**
   - Partitioned `matchExplanationRepository.findByJobMatchIdIn(...)` and `jobLocationRepository.findByJobIdIn(...)` into bounded chunks of `200` (`IN_CLAUSE_BATCH_SIZE = 200`).
   - Extracted `buildResumePerformance(...)` so `getOverview` and `getInsights` reuse already-loaded applications, events, and resumes instead of re-querying.
3. **Interview Reporting Period Semantics:**
   - Removed future scheduled rounds from `periodRounds`. Historical counts (`totalRounds`, `completedRounds`, `cancelledRounds`, `byRoundType`, `recentFeedback`) are strictly bounded to `[periodStart, periodEndExclusive)`. `upcomingInterviews`, `assessmentsPending`, and `pastAwaitingUpdate` represent current active schedule state across matching applications.
4. **Global Filter Consistency (`LocationNormalizer` & `generatedAt`):**
   - Added `vizag` ↔ `visakhapatnam` to `LocationNormalizer`.
   - Reused `LocationNormalizer.aliasesLower(...)` in both application filtering and skill intelligence (`job_locations` in bounded batches).
   - Applied `filter.inCurrentPeriod(m.getGeneratedAt())` in `getSkills(...)`.
5. **Frontend Reliability & Bundle Splitting (`AnalyticsPage.tsx`, `App.tsx`):**
   - Added `300ms` debounce to `company`, `role`, `location`, and `companySearch`.
   - Added automatic `companyPage` reset to `0` whenever global filters change.
   - Added `React.lazy` + `Suspense` route-level splitting for 7 workspace pages: initial JS bundle dropped from **`518.29 kB` (`141.08 kB` gzip)** → **`328.42 kB` (`96.75 kB` gzip)** (**36.6% smaller**, zero Vite chunk warnings!).

## 2. Live Stack Check
- `scripts/start-jobpilot.ps1 -CheckOnly`: **`EXIT_CODE=0`** (`READY`), PostgreSQL `localhost:5432` reachable, FastAPI `:8000` `HTTP 200` (`authCheck=True`), API `:8080` healthy, UI `:5173` healthy.
- Live probe against `http://localhost:8080/api/v1/analytics/{overview,applications,interviews,resumes,skills,companies,insights}` returned **`401 Unauthorized`** on all 7 endpoints (confirming live deployment, not `404`).

## 3. Resume Intelligence Gap Audit (Task 1.17.8.3)
Documented in full in [RESUME_INTELLIGENCE_GAP_AUDIT.md](RESUME_INTELLIGENCE_GAP_AUDIT.md). Existing Task 1.17.8.2 + 1.17.9.1 prerequisites satisfy Career Analytics; bullet-level contextual skill evidence and profile-vs-resume skill diff UI remain cleanly deferred.

## 4. Verification Matrix
| Check | Status | Evidence |
|---|---|---|
| `scripts/start-jobpilot.ps1 -CheckOnly` | `CONNECTED LOCAL VERIFIED` | `EXIT_CODE=0` (`READY`, FastAPI `HTTP 200`) |
| Live `/api/v1/analytics/*` probe | `CONNECTED LOCAL VERIFIED` | All 7 endpoints return `401` (live, protected) |
| `npm --prefix frontend run build` | `BUILD VERIFIED` | `built in 3.18s` — initial JS `328.42 kB` (`96.75 kB` gzip), `AnalyticsPage` lazy `42.57 kB` (`10.16 kB` gzip) |
| `node --experimental-strip-types --test` | `UNIT TEST VERIFIED` | `16/16 passed` (`376.16 ms`) |
| `python -m pytest ai-service -v` | `UNIT TEST VERIFIED` | `17 passed in 2.64s` |
| Full `mvn -f backend/pom.xml test` | `INTEGRATION VERIFIED` | `220` tests (`217` passed, `1` failure in `CareerAnalyticsIntegrationTest:248` expecting old `totalRounds=2` instead of corrected `1`, `0` errors, `2` skipped, `03:41 min`) — `[PERF H2] 1000-app overview executed in 1078 ms` *(Note: corrected arithmetic from earlier typo `219 passed`; `220 - 1 - 0 - 2 = 217`)* |
| Re-run after updating assertion | `INTEGRATION VERIFIED` | `CareerAnalyticsIntegrationTest` + `CareerAnalyticsAccuracyAndScaleIntegrationTest`: **`7/7 passed`** (`0` failures, `0` errors, `49.134 s`, `BUILD SUCCESS`; `[PERF H2] 1000-app overview executed in 407 ms`) |
| `git diff --check` | `PASS` | Clean |
| Authenticated Analytics tab screenshots | `NOT RUN` | Requires interactive sign-in with an isolated synthetic account |
