# Task 1.17.5 Implementation Audit — Reliability & Recommended Jobs

**Status:** `DONE` (Offline/Build/Unit & Integration Suite Verification; live multi-service browser walkthrough pending running PostgreSQL/FastAPI/Spring Boot)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V23` (zero schema changes)  
**New Dependencies:** None

---

## 1. Confirmed Defects & Root Causes Fixed (Stage A)

1. **`AI_SERVICE_API_KEY` Drift & HTTP 403:**
   - Added `serviceKeyConfigured` boolean indicator to FastAPI `/health` and added authenticated `GET /internal/v1/health/auth` endpoint (`app/main.py`, `app/config.py`).
   - Hardened `AiServiceProperties` (`isBaseUrlValid()`, `isServiceKeyConfigured()`, `getTrimmedServiceKey()`, `127.0.0.1:8000` default) and updated `AiResumeParserClient` and `AiMatchingClient` to distinguish `AI_SERVICE_INVALID_URL`, `AI_SERVICE_NOT_CONFIGURED`, `AI_SERVICE_AUTH_MISSING`, `AI_SERVICE_HTTP_403`, `AI_SERVICE_TIMEOUT`, and `AI_SERVICE_UNAVAILABLE`.
   - Updated `ResumeParsingService` to preserve existing `PARSED` resume results during transient infrastructure/auth failures and emit user-friendly messages.
2. **Windows PowerShell 5.1 Launcher (`scripts/start-jobpilot.ps1`):**
   - Added safe `.env` validation (duplicate/blank key detection without printing values), preserved existing `AI_SERVICE_API_KEY`, refused ephemeral key generation when ports `8000`/`8080` are already occupied, added PostgreSQL TCP check, verified `/internal/v1/health/auth`, stripped backend secrets from Vite process env, persisted launcher-owned PIDs, and added `-Status`, `-Stop`, and `-CheckOnly` modes.
3. **Independent Gmail Delivery Controls & Starvation Fix:**
   - `EmailVerificationService` now checks `GMAIL_VERIFICATION_ENABLED` independently so `GMAIL_ENABLED=true` never overrides `GMAIL_VERIFICATION_ENABLED=false`.
   - `EmailDeliveryWorkerService` now enforces `GMAIL_LOGIN_EMAIL_ENABLED` and `GMAIL_JOB_ALERTS_ENABLED` independently even for previously queued rows, skips disabled types to prevent starvation, and fails closed on empty `GMAIL_RECIPIENT_ALLOWLIST`.

## 2. Stage B — Recommended Jobs & Explainable Match UI

- Extended `JobMatchRepository` with `JpaSpecificationExecutor<JobMatch>`, enriched `JobMatchResponse` with job metadata (`applicationUrl`, `location`, `workMode`, `employmentType`, `experienceMinYears`/`MaxYears`, `salaryMin`/`Max`/`Currency`, `postedAt`, `firstSeenAt`), and added server-side search/filter/sort parameters (`q`, `location`, `workMode`, `employmentType`, `confidenceLevel`, `minScore`, `qualifiedOnly`, `savedOnly`, `postedAfter`, `sortBy`) to `GET /api/v1/matches`.
- Enabled the `recommended` route in `App.tsx` and `navigation.ts` with `RecommendedJobsPage.tsx` (black-first design system, `MatchRing`, `TiltCard`, resume readiness banner, explainable details split panel, skill gap breakdown, `MatchScoreSlider`, optimistic save/unsave with rollback).

## 3. Zero Job Discovery Results — Diagnostic Breakdown
In the current local database, zero eligible/qualified counts can occur when:
1. Collection scheduler is disabled by default (`DISCOVERY_SCHEDULER_ENABLED=false`) and no verified ATS runs have populated `jobs` yet.
2. Automatic matching scheduler is disabled by default (`AUTO_MATCHING_ENABLED=false`).
3. Primary resume is missing or in `FAILED` parse state due to `AI_SERVICE_NOT_CONFIGURED` / `AI_SERVICE_HTTP_403` prior to this fix.
4. No external collection was performed during this task (per instructions).

## 4. Verification Status Matrix
- **AI Service (`python -m pytest ai-service -v`):** **`17 passed in 2.82s`** (`UNIT TEST VERIFIED`)
- **Frontend Build (`npm --prefix frontend run build`):** **`built in 2.94s`** — CSS `32.23 kB`, JS `355.05 kB` (`BUILD VERIFIED`)
- **Affected 6 Backend Test Classes:** **`Tests run: 23, Failures: 0, Errors: 0, Skipped: 1`** (`BUILD SUCCESS`, `01:13 min`, skipped = `liveSelfSend`) (`INTEGRATION VERIFIED`)
- **Full Backend Maven Suite (`mvn -f backend/pom.xml test`):** **`Tests run: 207, Failures: 0, Errors: 0, Skipped: 2`** (`BUILD SUCCESS`, `03:07 min`) (`INTEGRATION VERIFIED`)
- **PowerShell Launcher (`scripts/start-jobpilot.ps1`):** Syntax validated (`PS1_SYNTAX_OK`) and live `-Status` verified — caught running FastAPI PID `12292` returning `HTTP 503` on `/internal/v1/health/auth` without killing any process or exposing secrets (`LIVE LOCAL VERIFIED`)
- **Real Gmail Delivery:** `NOT RUN` (disabled & dry-run by default)
- **Live Multi-Service Browser Walkthrough & Desktop/Mobile Screenshots:** `PENDING USER EXECUTION` — blocked in current session until existing FastAPI PID `12292` (and backend PID `32404`) are restarted with a shared `AI_SERVICE_API_KEY` via `.\scripts\start-jobpilot.ps1`.
