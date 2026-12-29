# Task 1.17.10.1 Reliability Audit — Company Intelligence Hardening

**Status:** `DONE` (All Hardening Fixes Implemented, Full Automated Suites Green, Production Build Verified; Live PostgreSQL Row-Level Coverage Audit & Authenticated Browser Screenshots Not Run)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V24` (zero new migrations; `V1`–`V24` unchanged)  
**New Dependencies:** None

---

## 1. Confirmed Defects Fixed
1. **Unverified careers URL exposure (`CandidateCompanyService.java`):**
   - Removed the unsafe fallback `safeCareersUrl != null ? safeCareersUrl : c.getCareersUrl()` in `listCompanies(...)` and direct `c.getCareersUrl()` in `getCompanyDetail(...)`.
   - Added `resolveVerifiedCareersUrl(Company)` (returns URL **only** when `CareersVerificationStatus.VERIFIED`) and `sanitizeExternalUrl(String)` (allows only `http`/`https` with non-blank host and **no embedded credentials**).
   - Updated `CompaniesPage.tsx` to display `"Official careers page verification pending"` when `careersUrl` is `null`.
   - Verified by `CandidateCompanyIntelligenceIntegrationTest.unverifiedRedirectedOrCredentialBearingCareersUrlsAreNeverExposed`.
2. **Removed all `jobRepository.findAll().stream()` calls (`CandidateCompanyService.java`):**
   - Added `JobRepository.findByStatus(JobStatus)`, `findByCompanyIdAndStatus(UUID, JobStatus)`, and `countByCompanyIdAndStatus(UUID, JobStatus)`.
   - Added `ApplicationRepository.findByUserIdAndJobCompanyId(...)`, `countByUserIdAndJobCompanyIdAndAppliedAtIsNotNull(...)`, and `SavedJobRepository.countByUserIdAndJobCompanyId(...)`.
3. **Independent Company Profile loading (`CompaniesPage.tsx`):**
   - Replaced `Promise.all(...)` single point of failure with independent loading/error/retry states for `detail`, `insights`, `history`, and `companyJobs`.
4. **Server-side Company Openings pagination & saved-job hydration (`CompaniesPage.tsx`):**
   - Removed the hardcoded first-20 job cap by adding full server-side pagination (`"Showing X–Y of Z openings"`, Prev/Next controls).
   - Added `syncStatusForJobIds(...)` hydration per page via `SavedJobsContext`.

## 2. Final Reconciled Verification Matrix
| Check | Status | Exact Result |
|---|---|---|
| `.\scripts\start-jobpilot.ps1 -CheckOnly` | `CONNECTED LOCAL VERIFIED` | `EXIT_CODE=0` (`READY`, PostgreSQL `localhost:5432` reachable, FastAPI `:8000` `HTTP 200` `authCheck=True`, API `:8080` healthy, UI `:5173` healthy) |
| `mvn -f backend/pom.xml test` | `INTEGRATION VERIFIED` | **`Tests run: 223, Failures: 0, Errors: 0, Skipped: 2`** → **`221 passed`** (`03:52 min`, `BUILD SUCCESS`, exit `0`) |
| `python -m pytest ai-service -v` | `UNIT TEST VERIFIED` | **`17 passed in 3.04s`** (exit `0`) |
| `node --experimental-strip-types --test` | `UNIT TEST VERIFIED` | **`25/25 passed`** (`624.89 ms`, exit `0`) |
| `npm --prefix frontend run build` | `BUILD VERIFIED` | `built in 4.21s` — initial JS `329.26 kB` (`96.97 kB` gzip), `CompaniesPage` lazy `24.24 kB` (`5.68 kB` gzip), `ResumesPage` lazy `50.28 kB` (`14.18 kB` gzip), `AnalyticsPage` lazy `40.30 kB` (`9.45 kB` gzip), CSS `41.54 kB` (`8.15 kB` gzip), zero warnings |
| `git diff --check` | `PASS` | Clean (zero whitespace errors) |
| Read-only PostgreSQL row-level coverage audit & authenticated browser screenshots | `NOT RUN` | Live DB coverage SQL and interactive browser login against restarted `:8080` remain pending user execution |
