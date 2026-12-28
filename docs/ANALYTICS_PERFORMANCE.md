# Analytics Performance & Hardening — Task 1.17.9.1

## Key Optimizations Applied
1. **Eliminated duplicate DB reads inside `getOverview` / `getInsights`:**
   - Extracted `CareerAnalyticsService.buildResumePerformance(filter, currentResumes, scopedApps, reachedMap)` so insights reuse already-loaded applications, events, and resumes instead of re-querying all three tables.
2. **Eliminated unbounded SQL `IN` clauses:**
   - Partitioned `matchExplanationRepository.findByJobMatchIdIn(...)` and `jobLocationRepository.findByJobIdIn(...)` into bounded chunks of `200` (`IN_CLAUSE_BATCH_SIZE = 200`).
3. **Eliminated entity-list loading for `upcomingInterviews`:**
   - Replaced `.findByApplicationUserIdAndStatusInAndScheduledAtGreaterThanEqualOrderByScheduledAtAsc(...).size()` in `ApplicationStatisticsService` with a lightweight `COUNT` query.
4. **Excluded stale matches & inactive jobs at query time:**
   - `JobMatchRepository.findAllCurrentEligibleWithJobAndCompanyByUserId(...)` filters `m.latest = true AND m.stale = false AND j.status = ACTIVE` directly in SQL/JPQL (keeps valid below-threshold matches).
5. **Frontend debouncing & route-level code splitting:**
   - Added 300ms debounce to `company`, `role`, `location`, and `companySearch` inputs in `AnalyticsPage.tsx`.
   - Added `React.lazy` + `Suspense` route-level splitting in `App.tsx` for 7 heavy workspace pages.

## Notes on Benchmark Scope
- H2 `MODE=PostgreSQL` timings from `CareerAnalyticsAccuracyAndScaleIntegrationTest` validate functional correctness and bounded memory behavior on 1,000 synthetic applications; they **must not** be generalized as production PostgreSQL latency.
