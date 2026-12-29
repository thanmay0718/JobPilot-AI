# Frontend Recommended Jobs — JobPilot AI

Implemented in `Stage B — Task 1.17.5` inside the authenticated `AppShell` under the **Recommended Jobs** navigation route (`recommended`).

## Architecture & Data Sources
- **Component:** `frontend/src/features/recommended/RecommendedJobsPage.tsx`
- **Backend API:** `GET /api/v1/matches` (server-side `JpaSpecificationExecutor` filtering, pagination, and deterministic sorting)
- **Rescore API:** `POST /api/v1/matches/jobs/{jobId}`
- **Job Detail API:** `GET /api/v1/jobs/{jobId}` (official sanitized plain-text description)
- **Saved Jobs API:** `GET / POST / DELETE /api/v1/saved-jobs` (optimistic UI with rollback on API failure)
- **Resume Readiness:** `GET /api/v1/profile/resume` + `POST /api/v1/profile/resume/{id}/parse`

## Capabilities
- **Scope Tabs:** `Qualified Matches` (`qualifiedOnly=true`, matches Dashboard KPI totals identically), `All Evaluated`, `Below Threshold` (`belowThresholdOnly=true`), and `Saved Matches` (`savedOnly=true`).
- **Find My Matches Action:** User-triggered `POST /api/v1/matches/find-mine` with duplicate-click guard, real completion summary (`evaluated`, `qualified`, `belowThreshold`, `ineligible`, `alreadyCurrent`, `failed`), and automatic list/readiness refresh.
- **Authoritative Empty States:** Uses `GET /api/v1/matches/readiness` and strict primary-resume detection (`list.find((r) => r.primary) ?? null`; never falls back to `list[0]` or treats API failures as "no resume").
- **Server-Side Search & Filters:** Title/company search (300ms debounced + stale-response cancellation), location, work mode, employment type, confidence level, posted window, saved-only toggle, and `MatchScoreSlider` supporting explicit `0`, `25`, `50`, `75`, `90`, `100`.
- **Sorting:** Highest match first (`score_desc`), most recently posted (`posted_desc`), recently matched (`matched_desc`), company name (`company_asc`).
- **Explainable Details Panel:** Job overview, match summary (`MatchRing`, confidence, completeness, model version, timestamp), backend-provided "Why this job matches" explanations, compatibility badges, matched/missing required & preferred skills, component factor breakdown (`UNKNOWN` clearly distinguished from `0%`), and safe external posting links (`http`/`https` validated).
- **Zero Fabrication:** Never renders synthetic preview jobs or invented explanations in production.
