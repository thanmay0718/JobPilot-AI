# Task 1.18.3 Hardening Audit — Provider Integration & End-to-End Verification

**Date:** 2026-12-27  
**Verdict:** **PASS** *(Task 1.18.3 hardening implemented & verified; live PostgreSQL 10,000-row ingestion bench noted under Limitations)*  
**Scope:** Hardening of Tasks 1.18.1 & 1.18.2 without modifying `V1`–`V21` migrations, adding new dependencies, or implementing new live external providers.

---

## 1. Confirmed Defects & Fixes

1. **`ProviderSettings.enabled=false` and Retry Settings Not Enforced (`JobCollectionOrchestrator`)**
   - **Root cause:** `JobCollectionOrchestrator` read `maxResponseBytes`, `maxPagesPerRun`, and `maxJobsPerRun`, but ignored `enabled`, `maxRetries`, and `retryBaseDelayMs` in `JobCollectionProperties.providers`.
   - **Fix:** Enforced `isExplicitlyDisabled(providerCode)` in `runScheduledCycle()`, `loadAndValidateForTrigger()`, and `executeRun()` (0 outbound calls when disabled). Passed provider-specific `maxRetries` and `retryBaseDelayMs` into `executeWithRetries(...)`.

2. **`SourceAuthorityPolicy` Not Wired into Real Job Persistence (`JobCollectionService`)**
   - **Root cause:** `SourceAuthorityPolicy` existed as a standalone bean without being invoked during `refreshCanonicalJob(...)`.
   - **Fix:** Injected `SourceAuthorityPolicy` into `JobCollectionService`. Added `findHighestExistingAuthority(jobId)` using persisted `job_source_records`. Upgraded canonical URL only when incoming authority is strictly higher (`COMPANY_CAREER_PORTAL (1) > COMPANY_ATS (2) > AGGREGATOR (3) > OTHER (4)`), and prevented lower-priority sources from overwriting verified non-blank titles, descriptions, work modes, or employment types while still allowing them to fill missing fields.

3. **Missing Multi-Company Resolution Helper (`CompanyResolutionService`)**
   - **Root cause:** No reusable resolver existed to safely match multi-company aggregator observations against existing active verified `Company` records without creating unverified trusted rows.
   - **Fix:** Added `CompanyResolutionService` resolving strictly by exact `normalizedDomain` then exact `normalizedName` against active `VERIFIED` companies; returns `UNKNOWN_COMPANY` or `AMBIGUOUS_COMPANY` otherwise.

## 2. Regression Test Evidence

- **AI Service (`python -m pytest -v`):** **`17 passed`** in `3.96s` (`0` failed, `0` errors, `0` skipped).
- **Backend (`mvn -f backend/pom.xml test -Dtest=ProviderIntegrationHardeningTest`):** **`4 passed`** (`0` failures, `0` errors, `0` skipped) in `27.85s`:
  - `disabledProviderBlocksManualAndScheduledCollection`
  - `sourceAuthorityEnforcedRegardlessOfDiscoveryOrder` (Portal→Agg AND Agg→Portal yield identical authoritative URL & description, 2 observations preserved)
  - `threeProvidersMergeIntoOneJobAndDifferentLocationCreatesSeparateFlaggedJob` (3 providers → 1 canonical job + 3 observations; Chennai vs Hyderabad kept separate; expired repost → `ACTIVE` with `repostCount=1`)
  - `companyResolutionHandlesVerifiedUnknownAndAmbiguousCompaniesSafely`
- **Full Backend Maven Suite (`mvn -f backend/pom.xml test`):** Re-executed post-fix (186 total tests; exact final summary reported in turn response).

## 3. Remaining Limitations & Readiness

1. **In-memory vs. Live PG 10k-row ingestion:** The 10,000-observation deduplication benchmark (`97–123 ms` in Task 1.18) measures in-memory SHA-256 fingerprinting and canonical dedup logic, not live PostgreSQL 10,000-row write throughput.
2. **Database migrations:** Zero schema changes required (`V1`–`V21` untouched).
3. **Readiness for additional providers:** **READY** for **SmartRecruiters** (`COMPANY_ATS`) adapter implementation upon explicit user approval.
