# Company Intelligence Performance Hardening — JobPilot AI

## Directory follow-up

The directory now calculates its global summary, filtered count and sorted page in SQL. It fetches company metadata only for the returned IDs. Locations use an EXISTS predicate so multiple locations do not multiply the count. The default order is qualified openings descending, highest current score descending with unknowns last, then openings descending, name and ID. The earlier description of findByStatus below describes the previous implementation. This change does not cover every query in individual profile tabs or Career Analytics.

Hardened in **Task 1.17.10.1**:
1. **Removed all `jobRepository.findAll().stream()` calls** in `CandidateCompanyService.java`:
   - `listCompanies(...)` → `jobRepository.findByStatus(JobStatus.ACTIVE)` (never loads expired/closed rows).
   - `getCompanyDetail(...)` → `jobRepository.findByCompanyIdAndStatus(companyId, JobStatus.ACTIVE)` (never loads unrelated companies' jobs).
   - `getCompanyInsights(...)` → `jobRepository.countByCompanyIdAndStatus(companyId, JobStatus.ACTIVE)` (DB-level `COUNT`).
2. **Scoped candidate history & saved-job counts:**
   - Added `ApplicationRepository.findByUserIdAndJobCompanyId(...)` and `countByUserIdAndJobCompanyIdAndAppliedAtIsNotNull(...)`.
   - Added `SavedJobRepository.countByUserIdAndJobCompanyId(...)`.
3. **Bounded `IN` batching:** `jobLocationRepository.findByJobIdIn(...)` and `matchExplanationRepository.findByJobMatchIdIn(...)` chunked at `<= 200` IDs.
4. **Independent profile loading & server-side job pagination:**
   - Removed `Promise.all(...)` single point of failure in `CompaniesPage.tsx` so `detail`, `insights`, `history`, and `companyJobs` load and fail independently.
   - Removed the hardcoded first-20 job cap by adding full server-side pagination (`"Showing X–Y of Z openings"`, Prev/Next) with `SavedJobsContext.syncStatusForJobIds(...)` hydration per page.
