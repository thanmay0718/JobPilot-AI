# Task 1.7 — Pre-Implementation Audit: Actual Job Collection Engine

## 1. Existing Schema & Entities Audited
- **`jobs`** (`V6__create_job_sources_and_jobs_tables.sql`, `Job.java`, `JobRepository.java`):
  - Existing columns: `id`, `company_id`, `canonical_url`, `canonical_url_hash`, `dedup_fingerprint`, `title`, `normalized_title`, `role_category`, `work_mode`, `employment_type`, `experience_min_years`, `experience_max_years`, `graduation_year_min`, `graduation_year_max`, `salary_min`, `salary_max`, `salary_currency`, `description`, `required_qualifications`, `status`, `posted_at`, `application_deadline`, `first_seen_at`, `last_seen_at`, `expired_at`, `repost_count`, `last_reposted_at`, `created_at`, `updated_at`.
  - Unique constraint: `uq_jobs_canonical_url_hash`. Index `idx_jobs_company_dedup (company_id, dedup_fingerprint)` (non-unique — cross-source dedup is application-enforced per ADR-008).
  - **Audit Finding**: Lifecycle/repost domain logic is already implemented and tested: `Job.recordSuccessfulObservation(Instant)` (EXPIRED/CLOSED → ACTIVE increments `repost_count`/`last_reposted_at`), `isEligibleForExpiration` (72h threshold), `markExpired`. The collection engine must reuse these methods — never mutate lifecycle fields directly.
  - `role_category` CHECK allows exactly the 5 target categories; `employment_type` CHECK currently allows only `FULL_TIME, INTERNSHIP, CONTRACT, GET_PROGRAM`.
- **`job_sources`** (`V6` + `V15`, `JobSource.java`, `JobSourceRepository.java`):
  - Full scheduling/health metadata already present: `source_code` (unique), `source_category`, `base_url`, `is_active`, `company_source_id` (FK), `ats_platform`, `source_type`, `discovery_priority`, `rate_limit_per_minute`, `concurrency_limit`, `backoff_seconds`, `health_status`, `last_attempted_at`, `last_success_at`, `last_failure_at`, `failure_count`, `consecutive_failure_count`, `last_http_status`, `last_error`, `last_response_duration_ms`, `source_metadata` (TEXT).
  - Repository exposes `findByActiveTrueOrderByDiscoveryPriorityAsc()` — the scheduling selection query.
- **`job_source_records`** (`V7`, `JobSourceRecord.java`, `JobSourceRecordRepository.java`):
  - Existing columns: `id`, `job_id` (NOT NULL), `job_source_id`, `company_source_id`, `external_job_id`, `original_url`, `normalized_url`, `content_hash` (CHAR(64)), `collected_at`, `first_seen_at`, `last_seen_at`, `is_active_at_source`.
  - Unique constraint: `uq_job_source_records_source_external_id (job_source_id, external_job_id)` — the ADR-008 Level-1 dedup key.
  - **Audit Finding**: Missing raw-payload storage, processing status/error category, dedup-decision persistence, and collection-run linkage.
- **`companies` / `company_sources`** (`V5` + `V15`): `CompanySource.ats_tenant_identifier` (VARCHAR 200) holds the verified provider board token (Greenhouse board token, Lever site slug, Ashby board name) detected by `AtsDetectionService`. `AtsPlatform` enum already contains `GREENHOUSE`, `LEVER`, `ASHBY`.
- **`job_locations`** (`V7`): `raw_location_text` NOT NULL, `city`/`state` nullable, `country_code` CHAR(2) NOT NULL DEFAULT 'IN', `is_remote` flag, `uq_job_locations_job_city_country_remote UNIQUE NULLS NOT DISTINCT`.
- **`job_skills`** (`V7`): linked to the `skills` vocabulary table; no structured skill data exists in any of the three public provider payloads.
- **No collection-run table exists** anywhere in the schema (searched for `collection_run`/`discovery_run`/`run_id` — 0 hits).
- **No JSONB columns exist** in the schema; JSON-ish values use TEXT mapped as `String` (e.g., `job_sources.source_metadata`) per ADR-009.

## 2. Reusable Components (Task 1.6)
- **`SourceHealthService`** — `recordJobSourceSuccess/recordJobSourceFailure` (all health transitions, 429 → failure recording) and `isEligibleForScheduling(JobSource, Instant)` (exponential backoff, cap 32×). The collection engine must route ALL health mutations through this service.
- **`DiscoverySchedulingProperties`** (`app.discovery.scheduling.*`) — provider concurrency limits; explicitly documents that periodic polling is deferred to Task 1.7.
- **`AtsDetectionService` + `StandardAtsRules`** — already extract tenant identifiers for Greenhouse/Lever/Ashby from verified source URLs (detection only; does not fetch jobs).
- **`UrlSafetyValidator`** — SSRF-safe URL validation, DNS pinning (`validateAndPin`), private-range blocking, `validateForOutboundFetch`, `normalizeUrl`.
- **`HttpProbeClient` / `JdkHttpProbeClient`** — pinned-socket, bounded-read HTTP precedent (5s connect / 8s read, 512 KB cap) — the pattern for provider fetches.
- **`JobSourceRegistryService`**, `CompanyRegistryService`, `AdminJobSourceController` — registry CRUD + health summary APIs.
- `BaseAuditEntity`/`BaseCreatedEntity`, `GlobalExceptionHandler`, `ApiErrorResponse`, `BusinessValidationException`/`ResourceNotFoundException`/`ResourceConflictException`, Springdoc OpenAPI, ADMIN RBAC (`/api/v1/admin/**` + `@PreAuthorize`).

## 3. Missing Functionality & Required Migration (`V16`)
`V1`–`V15` remain immutable. A forward-only migration `V16__add_job_collection_infrastructure.sql` is required:
1. **New table `job_collection_runs`**: per-run observability (`job_source_id` FK, `trigger_type` (MANUAL/SCHEDULED), `status` (RUNNING/COMPLETED/PARTIAL/FAILED), `started_at`, `finished_at`, per-run counters, `error_category`, `error_summary`) + index `(job_source_id, started_at DESC)`. Justification: run identity currently exists only implicitly (`collected_at` timestamps); deduplication/expiration auditing requires explicit run linkage.
2. **`job_source_records` extensions** (no duplicate table): `raw_payload` TEXT NOT NULL (preserve exactly what the provider returned; TEXT per ADR-009 — no JSONB anywhere in the schema and H2 test compatibility is required), `processing_status` (PENDING/PROCESSED/FAILED, default PENDING), `processing_error_category` VARCHAR(60), `collection_run_id` UUID FK → `job_collection_runs(id)` ON DELETE SET NULL, `dedup_decision` VARCHAR(40) nullable CHECK (the 6 decision values), `dedup_evidence` VARCHAR(1000), plus indexes on `collection_run_id` and `processing_status`.
3. **`jobs.employment_type` CHECK extension**: add `PART_TIME`, `TEMPORARY`, `UNKNOWN` (recreate `chk_jobs_employment_type`). Required because public provider payloads do expose part-time/temporary commitments (Ashby enum) and truthful "unknown" classification is preferable to fabricated `FULL_TIME` defaults. Backward compatible, additive change; entity enum extended identically.
4. **`jobs` table**: **no new columns required** — `dedup_fingerprint`, `canonical_url_hash`, observation timestamps, repost fields, and lifecycle status all exist.
5. **`job_source_records.job_id` stays NOT NULL**: every persisted record must link to a canonical job (created or matched in the same transaction). Records that cannot be normalized (e.g., missing external ID/title) are counted per-run with an error category and are not persisted. This avoids fragile cross-database (`H2` vs `PostgreSQL`) NOT-NULL relaxation DDL.

New code packages (following existing conventions): `job/collection/` (orchestration), `job/collection/adapter/` (contract + registry + Greenhouse/Lever/Ashby), `job/collection/normalization/`, `job/collection/deduplication/`, `job/collection/ingestion/`, `job/collection/lifecycle/`, `job/collection/scheduler/`.

## 4. Verified Provider APIs (official documentation, checked 2026-12-11)
- **Greenhouse**: `GET https://boards-api.greenhouse.io/v1/boards/{board_token}/jobs?content=true` — single unpaginated response; `jobs[]` with `id`, `title`, `updated_at`, `location.name`, `absolute_url`, `content` (HTML), `departments[]`, `offices[]`, `metadata[]`; `first_published` only on the per-job retrieve endpoint. Board token = `CompanySource.ats_tenant_identifier`; never inferred from the company name.
- **Lever**: `GET https://api.lever.co/v0/postings/{site}?mode=json` with `skip`/`limit` pagination; fields `id`, `text`, `categories.{location, commitment, team, department}`, `description`/`descriptionPlain`, `hostedUrl`, `applyUrl`, `workplaceType` (`on-site`/`remote`/`hybrid`/`unspecified`), optional `createdAt` epoch millis (present in payloads; treat as optional), `country`.
- **Ashby**: `GET https://api.ashbyhq.com/posting-api/job-board/{JOB_BOARD_NAME}` — single response; fields `jobs[].id` (when present), `title`, `location`, `secondaryLocations[]`, `department`, `team`, `workplaceType` (`OnSite`/`Remote`/`Hybrid`), `employmentType` (`FullTime`/`PartTime`/`Intern`/`Contract`/`Temporary`), `descriptionHtml`/`descriptionPlain`, `publishedAt` (ISO), `jobUrl`, `applyUrl`, `isListed`, `isRemote`. External ID falls back to the `jobUrl` path segment when `id` is absent.

## 5. Risks & Assumptions
- **SSRF/Network safety**: provider fetches must reuse the pinned-IP validation pattern (`UrlSafetyValidator.validateAndPin`) with bounded reads, connect/read timeouts, and no credentials for public endpoints.
- **Rate limits**: Greenhouse/Lever/Ashby rate limit public endpoints (Lever documents 429 for POST; GET rate limits may change without notice). Enforce `job_sources.rate_limit_per_minute` via a per-platform minimum request interval; treat HTTP 429 as a failure (recorded via `SourceHealthService`, exponential backoff already implemented). No retry storms.
- **No fabrication**: collection is skipped for any `job_sources` row whose linked `CompanySource` lacks a verified tenant identifier — recorded as a configuration error (`REQUIRES_MANUAL_REVIEW`), never guessed from company names.
- **H2 compatibility**: all V16 DDL must run on H2 `MODE=PostgreSQL` (test Flyway location excludes only the PostgreSQL-only `db/postgresql/V12`). TEXT columns, portable `TIMESTAMP WITH TIME ZONE` spelling, and standard `DROP CONSTRAINT`/`ADD CONSTRAINT` DDL are used.
- **Payload size**: job-board list responses with embedded HTML descriptions can be several MB; the provider HTTP client enforces a configurable max response size (default 10 MB) and stores payloads in TEXT columns without logging raw bodies.
- **Lifecycle isolation**: failed fetches/processing update `job_sources` health and run counters only; `jobs.status`, `jobs.last_seen_at` are mutated exclusively through `Job.recordSuccessfulObservation` on successful observations, and expiration remains the controlled 72-hour sweep (ADR-013).
- **Employment enum extension**: additive CHECK/enum change (`PART_TIME`, `TEMPORARY`, `UNKNOWN`) documented in the data dictionary; `UNKNOWN` is used when a provider gives no reliable signal instead of fabricating `FULL_TIME`.
- **Skills**: none of the three public provider APIs expose structured skill data; `job_skills` linking is deferred to the matching milestone ("associate skills only when supported").
- **Scheduling is sequential by design**: the discovery scheduler processes eligible sources one at a time in priority order with per-platform rate limiting; per-platform concurrency limits remain available for future parallelization.

## 6. Proposed Implementation Order
1. `V16` migration + entities/enums/repositories (`JobCollectionRun`, `ProcessingStatus`, `DedupDecision`, `CollectionRunStatus`, `CollectionRunTrigger`; extend `JobSourceRecord`, `JobEmploymentType`).
2. Provider HTTP client seam (pinned, bounded, SSRF-safe) + per-platform rate limiter.
3. Adapter contract (`JobSourceAdapter`, `AdapterRegistry`, `AdapterContext`, `AdapterResult`) + Greenhouse, Lever, Ashby adapters with pagination/timeout/rate-limit handling.
4. Normalization layer (`NormalizedJob`, `JobNormalizationService`, deterministic role-category classifier, HTML sanitizer, location parser).
5. Deduplication (`JobFingerprintService`, 3-level `JobDeduplicationService` with explicit decisions: `NEW_JOB`, `EXISTING_JOB_UPDATED`, `SAME_SOURCE_OBSERVATION`, `POSSIBLE_DUPLICATE`, `REPOSTED_JOB`, `MANUAL_REVIEW_REQUIRED`).
6. Ingestion (`RawJobPayload`, `JobIngestionService`), canonical storage + lifecycle (`JobCollectionService`, `JobLifecycleService`).
7. Orchestration (`JobCollectionOrchestrator`, `JobCollectionRunService`) + scheduler (`JobDiscoveryScheduler`, `@EnableScheduling`, config-gated).
8. Admin APIs: `POST /api/v1/admin/job-sources/{id}/collect`, `GET /api/v1/admin/job-sources/{id}/runs`.
9. Tests: unit tests with mocked HTTP + sanitized fixtures; H2 integration test for the end-to-end run; constraint/regression suite re-run.
10. Documentation: `DECISION_LOG.md` (ADR), `API_DOCUMENTATION.md`, `DATABASE_DESIGN.md`/`DATABASE_DATA_DICTIONARY.md`, `JOB_SOURCE_REGISTRY.md`, `TASK_TRACKER.md`; live PostgreSQL 18 verification.
