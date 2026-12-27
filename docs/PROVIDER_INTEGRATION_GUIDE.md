# Provider Integration Guide — PlacementPilot AI (Task 1.18.1)

This guide explains how to integrate a new job discovery provider into `backend/` without modifying resume parsing, AI matching, user preference filtering, notification orchestration, or Gmail delivery.

## 1. Provider Categories

| Category | Enum Value | Default Priority | Tenant Required? | Examples |
| --- | --- | --- | --- | --- |
| Official company career portal | `COMPANY_CAREER_PORTAL` | `1` (highest) | Yes | Verified official career pages |
| Company-specific ATS board | `COMPANY_ATS` | `2` | Yes | Greenhouse, Lever, Ashby, SmartRecruiters, Workday |
| Multi-company aggregator API | `AGGREGATOR` | `3` | **No** | Authorized APIs (e.g., FreeHire) |
| Other approved source | `OTHER` | `4` (lowest) | Depends on adapter | Approved partner feeds |

## 2. Step-by-Step Provider Onboarding

1. **Create an adapter** under `com.placementpilot.backend.job.collection.adapter.<provider>/` implementing `JobSourceAdapter`.
2. **Declare metadata**:
   - `platform()` — matching `AtsPlatform` enum value
   - `providerCode()` — unique uppercase identifier (used for `app.discovery.collection.providers.<code>.*`)
   - `category()` — `COMPANY_ATS`, `AGGREGATOR`, `COMPANY_CAREER_PORTAL`, or `OTHER`
   - `requiresCompanyTenant()` — return `false` for multi-company aggregators so no tenant is fabricated
3. **Map responses to `RawJobPayload`** — leave unknown fields `null` (never fabricate salaries, dates, or requirements).
4. **Use `AdapterContext`**:
   - Call `context.acquireRequestPermission()` before each HTTP request (enforces `ProviderRateLimiter`).
   - Respect `context.maxResponseBytes()`, `context.maxPagesPerRun()`, and `context.maxJobsPerRun()`.
   - Return `AdapterResult.failure(...)` on mid-pagination errors so partial results never expire active jobs.
5. **Configure safe defaults** in `application.properties` (all new providers start disabled):
   ```properties
   app.discovery.collection.providers.MY_PROVIDER.enabled=false
   app.discovery.collection.providers.MY_PROVIDER.max-pages-per-run=20
   app.discovery.collection.providers.MY_PROVIDER.max-jobs-per-run=250
   app.discovery.collection.providers.MY_PROVIDER.rate-limit-per-minute=30
   ```
6. **Add offline contract tests** modeled on `ProviderAdapterContractTest` (synthetic fixtures only, no live HTTP calls in CI).
7. **Enable only after compliance & contract verification**.

## 3. Onboarding a New Company on an Existing ATS
No code changes are required. Register the company and `CompanySource` with its verified `atsTenantIdentifier`, run ATS/URL verification, and provision the `JobSource` via `/api/v1/admin/job-sources/provision-verified`.

## 4. Offline Synthetic Aggregator Example
See `SyntheticAggregatorAdapter` inside `backend/src/test/java/com/placementpilot/backend/job/collection/adapter/ProviderAdapterContractTest.java` (test-only; never registered as a production Spring bean).
