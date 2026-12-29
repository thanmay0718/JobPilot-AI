# Task 1.17.10.3.1 Ingestion & Discovery Hardening Audit

**Status:** `DONE` (Strict 6-Source Allowlist Implemented, `-DiscoveryOnly` Backend Reuse Guard Fixed & Tested Live, Full Suites Green; Live Scheduled Ingestion Ready to Run)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V24` (zero new migrations; `V1`–`V24` unchanged)  
**New Dependencies:** None

---

## 1. Confirmed Defects Fixed
1. **Strict six-source discovery allowlist (`JobCollectionProperties.java`, `JobCollectionOrchestrator.java`):**
   - Added `restrictToAllowedSources` (`false` default) and `allowedSourceCodes` (`Set<String>`).
   - `JobCollectionOrchestrator.isSourceAllowedByRolloutPolicy(...)` is enforced inside `runScheduledCycle(...)` and **fails closed** when `restrictToAllowedSources=true` and `allowedSourceCodes` is empty.
   - Any unauthorized 7th source is strictly skipped.
   - Covered by `RestrictedSourceAllowlistTest` (`3/3 passed`).
2. **`-DiscoveryOnly` refusing to reuse an unverified backend (`scripts/start-jobpilot.ps1`):**
   - Previously reused any healthy backend listening on port `8080` without verifying effective automation flags.
   - Now throws immediately with a clear error when port `8080` is already occupied under `-DiscoveryOnly`, and passes process-scoped `APP_DISCOVERY_COLLECTION_RESTRICT_TO_ALLOWED_SOURCES=true` plus the exact 6-source allowlist (`GREENHOUSE_GROWW,GREENHOUSE_GLEANWORK,ASHBY_AIPRISE,ASHBY_COMMURE,ASHBY_HEADOUT,ASHBY_SARVAM`) when starting fresh.
   - **Verified live:** running `.\scripts\start-jobpilot.ps1 -DiscoveryOnly` while PID `35240` occupied port `8080` immediately triggered the refusal guard without modifying `.env` or killing the process.

## 2. Final Reconciled Verification Matrix
| Check | Status | Exact Result |
|---|---|---|
| `.\scripts\start-jobpilot.ps1 -CheckOnly` | `CONNECTED VERIFIED` | `EXIT=0` (`READY`, `state=AUTOMATION DISABLED`, FastAPI `HTTP 200` `authCheck=True`) |
| `.\scripts\start-jobpilot.ps1 -DiscoveryOnly` reuse guard | `LIVE VERIFIED` | Refused unverified running backend on `:8080` (PID `35240`) |
| `mvn -f backend/pom.xml test` | `OFFLINE VERIFIED` | **`Tests run: 229, Failures: 0, Errors: 0, Skipped: 2`** → **`227 passed`** (`02:11 min`, `BUILD SUCCESS`, exit `0`) |
| `python -m pytest ai-service -v` | `OFFLINE VERIFIED` | **`17 passed in 1.37s`** (exit `0`) |
| `node --experimental-strip-types --test` | `OFFLINE VERIFIED` | **`26/26 passed`** (`250.18 ms`, exit `0`) |
| `npm --prefix frontend run build` | `BUILD VERIFIED` | **`built in 1.46s`** — initial JS `330.68 kB` (`97.50 kB` gzip), zero warnings |
| `git diff --check` | `PASS` | Clean (zero whitespace errors) |
| Live scheduled ingestion into PostgreSQL (`264` openings) | `NOT RUN` | Stop existing `:8080` (`.\scripts\start-jobpilot.ps1 -Stop`) and run `.\scripts\start-jobpilot.ps1 -DiscoveryOnly` |
