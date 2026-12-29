# Task 1.17.10.3 Live Discovery Audit — ATS Feeds, Classification Fix & Discovery-Only Mode

**Status:** `DONE` (6/6 Public ATS Feeds Verified Live `HTTP 200`, Word-Boundary Bug Fixed, `-DiscoveryOnly` Launcher Mode Implemented, Full Automated Suites Green)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V24` (zero new migrations; `V1`–`V24` unchanged)  
**New Dependencies:** None

---

## 1. Root Cause & Fix — Substring `"intern"` Misclassification
- **Observed in live PostgreSQL:** `Assistant Manager - Internal Audit` and `Senior Associate - Internal Audit` (Groww) were both persisted as `employment_type = INTERNSHIP` because `lower.contains("intern")` matched `"internal"`.
- **Fixed in 4 files** using word-boundary regex `\bintern(ship|s)?\b`:
  - `JobNormalizationService.java`
  - `RoleCategoryClassifier.java`
  - `GreenhouseJobAdapter.java`
  - `LeverJobAdapter.java`
- **Regression test added:** `JobClassificationWordBoundaryTest.internalAuditIsNeverMisclassifiedAsInternship` (passes).

## 2. Six-Source Live Public ATS Probe (`2026-12-28`)
All 5 previously unattempted sources (`ASHBY_AIPRISE`, `ASHBY_COMMURE`, `ASHBY_HEADOUT`, `ASHBY_SARVAM`, `GREENHOUSE_GLEANWORK`) are verified active companies with valid tenants — they had simply never been collected because `DISCOVERY_SCHEDULER_ENABLED=false`.

| Company | Provider | Tenant | Public Feed HTTP | Live Openings |
|---|---|---|---|---|
| Groww | `GREENHOUSE` | `groww` | `HTTP 200` | `8` |
| Glean | `GREENHOUSE` | `gleanwork` | `HTTP 200` | `111` |
| AiPrise | `ASHBY` | `aiprise` | `HTTP 200` | `16` |
| Commure | `ASHBY` | `Commure` | `HTTP 200` | `64` |
| Headout | `ASHBY` | `headout` | `HTTP 200` | `15` |
| Sarvam AI | `ASHBY` | `sarvam` | `HTTP 200` | `50` |
| **Total** | — | **`6` sources** | **All `200`** | **`264`** |

## 3. Discovery-Only Mode Implemented (`scripts/start-jobpilot.ps1 -DiscoveryOnly`)
- Enables `DISCOVERY_SCHEDULER_ENABLED=true` **process-scoped only** (never modifies `backend/.env`).
- Forces `AUTO_MATCHING_ENABLED=false`, `NOTIFICATIONS_ORCHESTRATION_ENABLED=false`, `GMAIL_ENABLED=false`, `GMAIL_DRY_RUN=true`, `GMAIL_VERIFICATION_ENABLED=false`, `GMAIL_LOGIN_EMAIL_ENABLED=false`, and `GMAIL_JOB_ALERTS_ENABLED=false`.

## 4. Final Reconciled Verification Matrix
| Check | Status | Exact Result |
|---|---|---|
| `.\scripts\start-jobpilot.ps1 -CheckOnly` | `CONNECTED VERIFIED` | `EXIT=0` (`READY`, `state=AUTOMATION DISABLED`, FastAPI `HTTP 200` `authCheck=True`) |
| `.\scripts\check-jobpilot-coverage.ps1` | `CONNECTED VERIFIED` | PostgreSQL `V24` baseline captured (`14` registered, `10` visible, `6` enabled sources, `8` active jobs, `0` matches/alerts/duplicates) |
| Live public ATS probe (6 feeds) | `LIVE VERIFIED` | All 6 feeds return `HTTP 200` (`264` total live public openings) |
| `mvn -f backend/pom.xml test` | `OFFLINE VERIFIED` | **`Tests run: 226, Failures: 0, Errors: 0, Skipped: 2`** → **`224 passed`** (`03:56 min`, `BUILD SUCCESS`, exit `0`) |
| `python -m pytest ai-service -v` | `OFFLINE VERIFIED` | **`17 passed in 3.62s`** (exit `0`) |
| `node --experimental-strip-types --test` | `OFFLINE VERIFIED` | **`26/26 passed`** (`489.37 ms`, exit `0`) |
| `npm --prefix frontend run build` | `BUILD VERIFIED` | **`built in 5.03s`** — initial JS `330.68 kB` (`97.50 kB` gzip), zero warnings |
| Scheduled DB ingestion of all 264 openings | `NOT RUN` | Stop running `:8080` and launch `.\scripts\start-jobpilot.ps1 -DiscoveryOnly` to execute scheduled collection |
| Live Gmail job-alert sends | `NOT RUN` | Strictly disabled by default |
