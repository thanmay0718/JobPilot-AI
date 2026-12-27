# Task 1.18 Implementation Audit — Extensible Multi-Platform Job Discovery Engine (1.18.1 & 1.18.2)

**Date:** 2026-12-27  
**Verdict:** **PASS** *(Task 1.18.1 and Task 1.18.2 implemented & verified; future live provider integrations remain planning-only)*  
**Scope:** Authorized subtasks **1.18.1** (extensible provider architecture) and **1.18.2** (cross-platform deduplication & source authority policy). No new live external providers were implemented, no Flyway migrations were modified or added (`V1`–`V21` intact), and no new dependencies were introduced.

---

## 1. Implementation Summary

### Task 1.18.1 — Extensible Provider Architecture
- Added `ProviderCategory` (`COMPANY_CAREER_PORTAL`, `COMPANY_ATS`, `AGGREGATOR`, `OTHER`) with explicit default source authority priorities (`1`–`4`).
- Added `ProviderDescriptor` record for zero-switch provider introspection.
- Enhanced `JobSourceAdapter` with backward-compatible default methods: `providerCode()`, `category()`, `requiresCompanyTenant()`, and `descriptor()`.
- Enhanced `AdapterContext` with `maxPagesPerRun` and `maxJobsPerRun` (plus backward-compatible constructor).
- Enhanced `AdapterRegistry` with `forProviderCode(...)`, `descriptors()`, and tenant-optional context creation for multi-company `AGGREGATOR` adapters (`requiresCompanyTenant() == false`).
- Enhanced `JobCollectionProperties` with per-provider `ProviderSettings` map (`providers.<code>.*`), defaulting new providers to `enabled=false`.
- Enhanced `JobCollectionOrchestrator` to check `adapter.requiresCompanyTenant()` before failing on missing tenant identifiers and pass per-provider `maxResponseBytes`, `maxPagesPerRun`, and `maxJobsPerRun` into `AdapterContext`.

### Task 1.18.2 — Cross-Platform Deduplication & Source Authority
- Added `SourceAuthorityPolicy` enforcing deterministic priority (`COMPANY_CAREER_PORTAL` `1` > `COMPANY_ATS` `2` > `AGGREGATOR` `3` > `OTHER` `4`) and safe URL/field upgrade rules (never overwriting higher-authority URLs with aggregator links or non-blank data with blanks).
- Extended `JobFingerprintService.TRACKING_PARAMS` to strip common aggregator tracking params (`fbclid`, `gclid`, `trk`, `trackingid`, `icid`, `mc_cid`, `mc_eid`, `li_fat_id`) while preserving meaningful parameters (e.g., `jobId`).

## 2. Automated Test & Benchmark Results

- **AI Service (`python -m pytest -v`):** **`17 passed`** in `2.70s` (`0` failed, `0` errors, `0` skipped).
- **Backend (`mvn -f backend/pom.xml test`, H2 `MODE=PostgreSQL`):** **`Tests run: 182, Failures: 0, Errors: 0, Skipped: 2`** — **`BUILD SUCCESS`** (`1m35s`).
  - `ProviderAdapterContractTest` (`4` tests) — offline synthetic aggregator (no tenant required), ATS tenant requirement, empty/`429`/`5xx` handling, default-disabled config.
  - `CrossSourceDeduplicationAndScaleTest` (`3` tests) — tracking param stripping, `SourceAuthorityPolicy`, and 10,000-observation deduplication benchmark.
- **Measured Fingerprinting & Dedup Benchmark (in-memory, single-JVM):**
  - `companies=100`, `observations=10000`, `canonical=5000`, `duplicates=5000` → **`123 ms`**
  - `companies=500`, `observations=10000`, `canonical=5000`, `duplicates=5000` → **`97 ms`**
  - `companies=1000`, `observations=10000`, `canonical=5000`, `duplicates=5000` → **`102 ms`**

## 3. Future Provider Feasibility Matrix (Planning Only)

| Provider | Method | Auth | Free/Paid | Compliance Notes | Priority |
| --- | --- | --- | --- | --- | --- |
| SmartRecruiters | Official public Posting API | None for public boards | Free | Authorized public endpoint | **P1** (next) |
| Workday | Public career-site CXS JSON | None (board-specific) | Free | Verify per-tenant terms; strict rate limit | **P2** |
| FreeHire | External API (needs terms check) | Verify | Verify | Confirm API ToS, rate limits, attribution before enabling | **P2** |
| Official company portals | Authorized feeds/APIs | Varies | Free | No arbitrary scraping | **P1** |
| LinkedIn | Official Partner API / user alerts | OAuth Partner | Restricted/Paid | No unauthorized scraping | **Deferred** |
| Indeed | Publisher/Partner API | API key | Restricted | Verify program eligibility & ToS | **Deferred** |
| Naukri | Official Partner API | Partner | Paid/Restricted | No unauthorized scraping | **Deferred** |
| Wellfound / Unstop / Internshala | Verify official feeds | Unknown | Unknown | Do not scrape without authorization | **Deferred** |

## 4. Remaining Limitations & Next Subtask
- Live PostgreSQL `V1`–`V21` schema was unchanged in Task 1.18 (no new migration required).
- Benchmark measures in-memory SHA-256 fingerprinting and canonical dedup logic (not live DB write throughput across 10,000 rows).
- **Recommended next approved subtask:** Implement **SmartRecruiters** (`COMPANY_ATS`) adapter using this framework with offline contract fixtures.
