# Task 1.17.10 Implementation Audit — Company Intelligence & Stage B Corrections

**Status:** `DONE` (All Automated Suites Green, Production Build Verified; Authenticated Browser Screenshots Not Run)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V24` (zero new migrations; `V1`–`V24` unchanged)  
**New Dependencies:** None

---

## 1. Stage B — Task 1.17.9.2 Corrections
1. **Removed hardcoded skill proficiency (`ResumeIntelligencePanels.tsx`):**
   - `SkillEvidencePanel` now opens an explicit confirmation modal displaying the skill name and supporting resume excerpts, requiring the user to choose `category`, `proficiencyLevel` (`BEGINNER`/`INTERMEDIATE`/`ADVANCED`/`EXPERT`), and `primary` toggle before calling `skillsApi.add(...)`.
2. **Fixed stale in-flight analysis responses (`ResumeIntelligencePanels.tsx`):**
   - Invalidates `seqRef.current` on `selectedJobId`, `selectedId`, `compareResumeId`, `user?.id` switch, and unmount. Validates response identity (`jobId`, `resumeId`) before rendering and resets `analyzing` reliably.
3. **Reusable paginated `JobPicker.tsx`:**
   - Replaced the 12-row `<select>` with a debounced (`280ms`), server-side paginated active job picker with sequence guards, retry support, and total count display.
4. **Job-to-Resume contextual navigation:**
   - Wired `onAnalyzeJob(jobId)` through `App.tsx` into `ResumesPage` (`initialJobId` preselects `Job Analysis` tab).

## 2. Stage C — Company Intelligence Workspace
- **Backend (`com.placementpilot.backend.company`):**
  - `CandidateCompanyDtos.java` (candidate-safe DTOs; excludes internal discovery/admin fields)
  - `CandidateCompanyService.java` (exposes only `active = true AND verificationStatus = VERIFIED`; alias-aware location filtering; **combined job-level filters require a single opening to satisfy all conditions together**; excludes stale matches & inactive jobs; bounded `200`-row `IN` batches; strictly user-scoped history)
  - `CandidateCompanyController.java` (`GET /api/v1/companies`, `/filters`, `/{companyId}`, `/{companyId}/insights`, `/{companyId}/history`)
  - Verified by `CandidateCompanyIntelligenceIntegrationTest`.
- **Frontend (`frontend/src/features/companies/`):**
  - `CompaniesPage.tsx` (lazy-loaded directory with Grid/List view, summary cards, debounced search, expandable filters, pagination + 5-tab dedicated Company Profile: Overview, Open Positions, Your Matches, Skills & Requirements, Application History; integrated with `SavedJobsContext`).
  - `companyUtils.ts` + `frontend/tests/companyUtils.test.mjs` (`4/4` tests).

## 3. Final Reconciled Verification Matrix
| Check | Status | Exact Result |
|---|---|---|
| `.\scripts\start-jobpilot.ps1 -CheckOnly` | `CONNECTED LOCAL VERIFIED` | `EXIT_CODE=0` (`READY`, FastAPI `HTTP 200` `authCheck=True`) |
| `mvn -f backend/pom.xml test` | `INTEGRATION VERIFIED` | **`Tests run: 222, Failures: 0, Errors: 0, Skipped: 2`** → **`220 passed`** (`02:12 min`, `BUILD SUCCESS`, exit `0`) |
| `python -m pytest ai-service -v` | `UNIT TEST VERIFIED` | **`17 passed in 0.92s`** (exit `0`) |
| `node --experimental-strip-types --test` | `UNIT TEST VERIFIED` | **`25/25 passed`** (`228.88 ms`, exit `0`) |
| `npm --prefix frontend run build` | `BUILD VERIFIED` | `built in 1.52s` — initial JS `329.26 kB` (`96.97 kB` gzip), `CompaniesPage` lazy `22.06 kB` (`5.31 kB` gzip), `ResumesPage` lazy `50.28 kB` (`14.18 kB` gzip), `AnalyticsPage` lazy `40.30 kB` (`9.45 kB` gzip), CSS `41.54 kB` (`8.15 kB` gzip) |
| `git diff --check` | `PASS` | Clean (zero whitespace errors) |
| Authenticated interactive browser screenshots (`Companies` + `Resumes` + `Analytics`) | `NOT RUN` | Running `:8080` must be restarted to serve `/api/v1/companies/*` and signed in with an isolated synthetic account |

## 4. Known Follow-Ups
- Dedicated DB-level SQL `GROUP BY` / `COUNT` query rewrite for `CandidateCompanyService` and `CareerAnalyticsService` at 500+ company / 5,000+ job scale.
- Authenticated browser QA screenshots across desktop and mobile viewports after restarting `:8080`.
