# Task 1.17.10.2 Automation Audit — Coverage, Readiness & Delivery Safety

**Status:** `DONE` (Read-Only PostgreSQL Coverage Audited, Automation Diagnostics Added, Full Suites Green; Live Collection & Live Job-Alert Self-Send Require Explicit User Approval)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V24` (zero new migrations; `V1`–`V24` unchanged)  
**New Dependencies:** None

---

## 1. Evidence Matrix
| Capability | Actual Result | Status |
|---|---|---|
| Registered companies | `14` (`10` active/verified = `2.00%` of 500 target, `4` pending, `0` rejected) | `CONNECTED VERIFIED` |
| Verified companies | `10` (`5` with verified careers URL records, `1` with active jobs) | `CONNECTED VERIFIED` |
| Functional job sources | `6` enabled (`2` Greenhouse [`1` nonempty run], `4` Ashby [`0` attempted]) | `CONNECTED VERIFIED` |
| Genuine openings collected | `8` active canonical jobs (`2` internship, `6` unknown type; latest `2026-12-24 14:34:51Z`) | `CONNECTED VERIFIED` |
| Automatic discovery | `DISCOVERY_SCHEDULER_ENABLED=false` | `IMPLEMENTED` (disabled by default) |
| Actual FastAPI matching | `:8000` `/internal/v1/health/auth` `HTTP 200`; `0` current DB matches | `CONNECTED VERIFIED` (health) / `OFFLINE VERIFIED` (matching) |
| Resume-specific scores | `SideEffectFreeResumeAnalysisIntegrationTest` + `matching_engine.py` (`17/17`) | `OFFLINE VERIFIED` |
| Missing skills | `EmailTemplateRenderer` + `CareerAnalyticsService` + `resumeEvidenceUtils` | `OFFLINE VERIFIED` |
| Duplicate prevention | `0` duplicate alerts / emails / repeated sends in live DB; verified in `EndToEndAutomationPipelineIntegrationTest` | `CONNECTED VERIFIED` (DB clean) / `OFFLINE VERIFIED` (pipeline) |
| Notification generation | `NOTIFICATIONS_ORCHESTRATION_ENABLED=false`; `0` linked alerts | `OFFLINE VERIFIED` |
| Gmail dry-run | `GMAIL_ENABLED=false`, `GMAIL_JOB_ALERTS_ENABLED=false`, `GMAIL_DRY_RUN=false`, creds & allowlist present | `OFFLINE VERIFIED` |
| Gmail provider acceptance (job alerts) | `0` job-alert emails sent | `NOT RUN` (awaiting explicit approval) |
| Actual inbox receipt (job alerts) | `0` | `NOT RUN` (awaiting explicit approval) |
| Authenticated browser QA | — | `NOT RUN` |

## 2. Verification Results
- **`.\scripts\start-jobpilot.ps1 -CheckOnly`:** **`EXIT=0`** (`READY`, `state=AUTOMATION DISABLED`, FastAPI `HTTP 200` `authCheck=True`)
- **`.\scripts\check-jobpilot-coverage.ps1`:** read-only PostgreSQL `V24` snapshot (`2026-12-28 15:36:46.700754+00`)
- **`mvn -f backend/pom.xml test`:** **`Tests run: 225, Failures: 0, Errors: 0, Skipped: 2`** → **`223 passed`** (`02:44 min`, `BUILD SUCCESS`, exit `0`)
- **`python -m pytest ai-service -v`:** **`17 passed in 2.14s`** (exit `0`)
- **`node --experimental-strip-types --test`:** **`26/26 passed`** (`380.65 ms`, exit `0`)
- **`npm --prefix frontend run build`:** **`built in 3.23s`** — initial JS `330.68 kB` (`97.50 kB` gzip), zero warnings
