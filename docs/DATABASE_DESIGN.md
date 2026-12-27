# Database Design — PlacementPilot AI

> [!NOTE]
> This document defines the **Phase 1, Task 1.3 (Stage A)** PostgreSQL 18 schema architecture for **PlacementPilot AI**. Implementation (Java entities, repositories, and Flyway `V2+` migrations) is gated on explicit approval of Stage A.  
> See [DATABASE_ER_DIAGRAM.md](DATABASE_ER_DIAGRAM.md) for the Mermaid ER diagram and [DATABASE_DATA_DICTIONARY.md](DATABASE_DATA_DICTIONARY.md) for the full column-level data dictionary.

---

## 1. Design Principles & Conflicts Resolved

- **Single Owner (`ADR-002`)**: Only `backend/` (Spring Boot) connects to and migrates PostgreSQL. `ai-service/` and `job-discovery/` interact exclusively via `/internal/v1` APIs.
- **Relational Purity**: Multi-value attributes (skills, locations, roles, tags) are modeled in normalized child/join tables — never comma-separated strings or unnecessary `JSONB` blobs.
- **UUID Primary Keys & UTC Timestamps**: Every table uses `UUID` primary keys and `TIMESTAMPTZ` in UTC.
- **Auditability & Immutability**: `application_events` and `notification_delivery_logs` provide immutable state/delivery history; `job_source_records` preserves full multi-source provenance.

### Conflicts & Evolutions from Phase 0 Conceptual Docs
1. **`candidate_profiles` -> `user_profiles` + child tables**: Phase 0 conceptual docs listed a single `candidate_profiles` table with inline `skills`/`preferred_locations`. Task 1.3 normalizes this into `user_profiles`, `educations`, `work_experiences`, `projects`, `resumes`, `user_skills`, `job_preferences`, `preferred_locations`, and `preferred_roles`.
2. **`job_postings` -> `jobs` + `job_sources` + `job_source_records`**: Phase 0 listed `job_postings` with a single `external_job_id`. Task 1.3 separates canonical `jobs` from `job_source_records` so one real job discovered across multiple sources (company career page + ATS + aggregator) never creates duplicate canonical job rows.
3. **`companies` CSV `company_id` -> `companies.slug` + `company_sources` + `company_tags`**: Preserves all 16 fields of [COMPANY_SEED_SPECIFICATION.md](COMPANY_SEED_SPECIFICATION.md) while mapping `company_id` to `companies.slug` (with `UUID` PK `id`), `supported_roles` to `company_tags`, and ATS/source fields to 1:N `company_sources`.
4. **`notification_logs` -> `notifications` + `notification_delivery_logs`**: Separates logical user notifications (including in-app read state) from per-channel delivery attempts, retries, and dead-letter tracking.

---

## 2. Complete Table Specifications (30 Tables)

### 2.1 User Management & Authentication
- **`users`**: `id (UUID PK)`, `email (UNIQUE)`, `password_hash`, `account_status`, `email_verified`, `email_verified_at`, `last_login_at`, `deleted_at` (soft delete for account deactivation), `created_at`, `updated_at`.
- **`roles`**: `id (UUID PK)`, `name (UNIQUE: CANDIDATE, ADMIN)`, `description`, `created_at`, `updated_at`.
- **`user_roles`**: `id (UUID PK)`, `user_id (FK -> users)`, `role_id (FK -> roles)`, `assigned_at`, `created_at`. Unique `(user_id, role_id)`.
- **`refresh_tokens`**: `id (UUID PK)`, `user_id (FK -> users)`, `token_hash (UNIQUE)`, `expires_at`, `revoked_at`, `device_info`, `created_at`, `updated_at`.
- *Permissions omitted*: Coarse-grained RBAC (`CANDIDATE`, `ADMIN`) is sufficient for Phase 1–2; a `permissions` table can be added later without breaking `user_roles`.

### 2.2 Candidate Profiles
- **`user_profiles`**: 1:1 with `users` (`user_id UNIQUE FK`). Stores `full_name`, `phone_number`, `college_name`, `degree`, `branch`, `graduation_year`, `academic_score` (`NUMERIC(5,2)`), `academic_score_type`, `experience_level`, `total_experience_years` (`NUMERIC(4,1)`), `github_url`, `linkedin_url`, `portfolio_url`, `profile_completion_pct`, `is_profile_complete`.
- **`educations`**: 1:N with `users`. Structured academic history (`institution_name`, `degree`, `field_of_study`, `start_date`, `end_date`, `is_current`, `grade_value`, `grade_scale`).
- **`work_experiences`**: 1:N with `users`. Structured internships/jobs (`company_name`, `job_title`, `employment_type`, `location`, `is_remote`, `start_date`, `end_date`, `is_current`, `description`).
- **`projects`**: 1:N with `users`. Portfolio/academic projects (`title`, `summary`, `tech_stack_summary`, `repository_url`, `live_url`, `start_date`, `end_date`).
- **`resumes`**: 1:N with `users`. File metadata only (`file_name`, `content_type`, `file_size_bytes`, `storage_provider: LOCAL | S3`, `storage_key UNIQUE`, `checksum_sha256`, `uploaded_at`, `is_primary`, `parse_status`, `parsed_at`). Binaries are never stored in PostgreSQL; a `ResumeStorageService` abstraction routes `LOCAL` filesystem storage (dev) and `S3`-compatible object storage (prod) behind a uniform interface.
- **`resume_parse_results`** (`V17`): 1:1 with `resumes` (`resume_id UNIQUE FK ON DELETE CASCADE`). Stores structured AI parse snapshots (`parser_version`, `parse_status`, `detected_format`, `overall_confidence`, `total_experience_months`, `experience_duration_status`, `parsed_payload_json TEXT`, `warnings_json TEXT`, `error_code`, `error_summary`, `parsed_at`) separately from candidate-entered profile tables.

### 2.3 Skills & Preferences
- **`skills`**: Canonical skill catalog (`id`, `name`, `normalized_name UNIQUE`, `category: TECHNICAL | NON_TECHNICAL | TOOL | DOMAIN`).
- **`user_skills`**: M:N join (`user_id`, `skill_id`, `proficiency_level`, `years_of_experience`, `is_primary`). Unique `(user_id, skill_id)`.
- **`job_preferences`**: 1:1 with `users` (`remote_preference`, `min_expected_salary NUMERIC(12,2)`, `max_expected_salary NUMERIC(12,2)`, `salary_currency CHAR(3)`, `min_match_score`, `notice_period_days`).
- **`preferred_locations`**: 1:N with `users` (`city`, `state`, `country_code`, `is_remote_region`). Unique `(user_id, city, country_code)`.
- **`preferred_roles`**: 1:N with `users` (`role_category`, `priority_rank`). Unique `(user_id, role_category)`.

### 2.4 Company Registry
- **`companies`**: `id (UUID PK)`, `slug (UNIQUE)`, `name`, `official_website`, `normalized_domain (UNIQUE)`, `careers_url`, `industry`, `description`, `country_code`, `headquarters_location`, `company_size_category`, `verification_status`, `last_verified_at`, `is_active`.
- **`company_sources`**: 1:N hiring sources per company (`company_id`, `ats_platform`, `ats_tenant_identifier`, `job_source_type`, `source_url`, `is_primary`, `is_active`, `last_crawled_at`, `last_crawl_status`). Unique `(company_id, source_url)`.
- **`company_tags`**: 1:N normalized tags (`company_id`, `tag_type: SUPPORTED_ROLE | SECTOR_TAG | HIRING_TIER`, `tag_value`). Unique `(company_id, tag_type, tag_value)`.

### 2.5 Job Discovery Infrastructure & Deduplication
- **`job_sources`**: Adapter registry (`source_code UNIQUE`, `source_name`, `source_category: ATS_PLATFORM | COMPANY_CAREER_PAGE | DIRECT_FEED | AGGREGATOR`, `base_url`, `is_active`).
- **`jobs`**: Canonical job (`company_id`, `canonical_url`, `canonical_url_hash UNIQUE`, `dedup_fingerprint`, `title`, `normalized_title`, `role_category`, `work_mode`, `employment_type`, `experience_min_years`, `experience_max_years`, `graduation_year_min`, `graduation_year_max`, `salary_min NUMERIC(12,2)`, `salary_max NUMERIC(12,2)`, `salary_currency`, `description`, `required_qualifications`, `status: ACTIVE | EXPIRED | CLOSED`, `posted_at`, `application_deadline`, `first_seen_at`, `last_seen_at`, `expired_at`, `repost_count`, `last_reposted_at`).
- **`job_locations`**: 1:N (`job_id`, `city`, `state`, `country_code`, `is_remote`, `raw_location_text`). Unique `NULLS NOT DISTINCT (job_id, city, country_code, is_remote)`.
- **`job_skills`**: M:N (`job_id`, `skill_id`, `requirement_type: REQUIRED | PREFERRED`). Unique `(job_id, skill_id)`.
- **`job_source_records`**: 1:N provenance (`job_id`, `job_source_id`, `company_source_id`, `external_job_id`, `original_url`, `normalized_url`, `content_hash`, `collected_at`, `first_seen_at`, `last_seen_at`, `is_active_at_source`). Unique `(job_source_id, external_job_id)`.

#### Deduplication, Expiration (72h) & Repost Strategy
1. **Exact Source Match**: Look up `(job_source_id, external_job_id)` in `job_source_records`. If found on a successful collection run, update `last_seen_at`, `collected_at`, and `content_hash`.
2. **Canonical URL Match**: Normalize URL (strip tracking/UTM params, lowercase host) -> SHA-256 `canonical_url_hash`. If matched in `jobs`, attach a new `job_source_records` row to that existing `jobs.id`.
3. **Cross-Source Content Match**: If URLs differ (e.g., company career page vs. aggregator), match active jobs by `dedup_fingerprint` (SHA-256 of `company_id + normalized_title + role_category`) + overlapping location; link `job_source_records` to the canonical `jobs.id`.
4. **Controlled Expiration (72-Hour Threshold)**:
   - Only **successful** source collection runs update `last_seen_at`; failed crawler executions never update observation timestamps and never expire jobs.
   - A controlled lifecycle process transitions `ACTIVE` jobs to `EXPIRED` (`expired_at = NOW()`) when `last_seen_at < NOW() - INTERVAL '72 hours'` (or `application_deadline < NOW()`).
5. **Repost History (Separated from Lifecycle Status)**:
   - `status` tracks lifecycle state (`ACTIVE`, `EXPIRED`, `CLOSED`) and never uses `REPOSTED` as a permanent status.
   - If a previously `EXPIRED` or `CLOSED` job reappears with the same canonical identity, it retains its canonical `jobs.id`, transitions `status = 'ACTIVE'`, increments `repost_count`, and sets `last_reposted_at = NOW()`.

### 2.6 Job Matching
- **`matching_algorithm_versions`**: `id`, `version_code (UNIQUE)`, `description`, `is_active`, `created_at`.
- **`job_matches`**: `id`, `user_id`, `job_id`, `algorithm_version_id`, `resume_id (NULLABLE FK -> resumes.id ON DELETE SET NULL)`, `resume_parse_result_id (NULLABLE FK -> resume_parse_results.id ON DELETE SET NULL)`, `match_score NUMERIC(5,2)`, `skill_match_score NUMERIC(5,2)`, `role_relevance_score NUMERIC(5,2)`, `data_completeness_score NUMERIC(5,2)`, `confidence_level VARCHAR(20) ('HIGH'|'MEDIUM'|'LOW')`, `location_compatible`, `graduation_eligible`, `experience_compatible`, `is_latest`, `is_stale`, `generated_at`. Added in forward-only `V18__add_match_explainability_and_confidence.sql`. Partial unique index `uq_job_matches_user_job_latest` on `(user_id, job_id) WHERE is_latest = TRUE`.
  - *Independent History & Recalculation*: When a candidate re-parses a resume (`ResumeParsingService`) or updates skills/profile/preferences or a job's `content_hash` changes, `job_matches.is_stale` is set to `TRUE`. Rescoring inserts a new `job_matches` row with `is_latest = TRUE` (preserving `algorithm_version_id` and `generated_at`) and marks the prior row `is_latest = FALSE`, retaining full match history.
- **`match_explanations`**: 1:1 with `job_matches` (`job_match_id UNIQUE FK`), storing `summary`, `matched_skills_summary`, `missing_skills_summary`, `eligibility_notes`, and `details_json` (`TEXT`, added in `V18` for structured skill comparisons, factor breakdown, tri-state fit statuses, and unknown data markers) so high-volume match feed queries avoid loading large `TEXT` columns.

### 2.7 Application Tracking (Human-in-the-Loop)
- **`applications`**: `id`, `user_id`, `job_id`, `job_match_id (NULLABLE FK -> job_matches.id ON DELETE SET NULL)`, `application_url`, `status (PENDING_APPROVAL | APPROVED | SKIPPED | SUBMITTED | INTERVIEW | OFFER | REJECTED | WITHDRAWN)`, `user_approved_at`, `applied_at`, `notes`. `UNIQUE (user_id, job_id)` enforces at most one application per user and canonical job. `job_match_id` optionally references the originating match snapshot; because `job_matches` preserves history rather than mutating old snapshots, applications remain decoupled from rescoring runs.
- **`application_events`**: Immutable audit log (`application_id`, `from_status`, `to_status`, `actor_type: USER | SYSTEM`, `actor_user_id`, `comment`, `occurred_at`, `created_at`).

### 2.8 Notifications
- **`notification_preferences`**: 1:1 with `users` (`timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata'`, `email_enabled`, `whatsapp_enabled`, `in_app_enabled`, `immediate_enabled`, `min_match_score`, `quiet_hours_start`, `quiet_hours_end`). Quiet hours and scheduled dispatch windows are evaluated in the user's configured IANA `timezone`, while all persisted event timestamps remain UTC `TIMESTAMPTZ`.
- **`notifications`**: Logical user notifications (`user_id`, `job_match_id`, `notification_type`, `title`, `body`, `is_read`, `read_at`, `idempotency_key UNIQUE`).
- **`notification_delivery_logs`**: Per-channel dispatch & retry log (`notification_id`, `channel: EMAIL | WHATSAPP | IN_APP`, `delivery_status: PENDING | SENT | FAILED | RETRY_SCHEDULED | DEAD_LETTER`, `attempt_count`, `max_attempts`, `next_retry_at`, `provider_message_id`, `error_code`, `error_message`, `idempotency_key UNIQUE`, `sent_at`).

---

## 3. Indexing Strategy & Scalability

### Planned Indexes
| Table | Index Name | Columns | Purpose |
| --- | --- | --- | --- |
| `users` | `uq_users_email` / `idx_users_status` | `(email)` / `(account_status)` | Login lookup; active user scans |
| `refresh_tokens` | `idx_refresh_tokens_user_id` | `(user_id)` | Token revocation per user |
| `user_profiles` | `idx_user_profiles_grad_exp` | `(graduation_year, experience_level)` | Candidate eligibility filtering |
| `companies` | `idx_companies_active_verified` | `(verification_status, is_active)` | Discovery scheduler target selection |
| `company_sources` | `idx_company_sources_company_active` | `(company_id, is_active)` | Per-company crawl scheduling |
| `jobs` | `idx_jobs_status_posted_at` | `(status, posted_at DESC)` | Active job feed sorting |
| `jobs` | `idx_jobs_status_last_seen` | `(status, last_seen_at)` | 72-hour expiration lifecycle scan |
| `jobs` | `idx_jobs_company_dedup` | `(company_id, dedup_fingerprint)` | Cross-source deduplication |
| `jobs` | `idx_jobs_role_status` | `(role_category, status)` | Role-filtered matching |
| `job_locations` | `idx_job_locations_city_remote` | `(city, is_remote)` | Location compatibility queries |
| `job_skills` | `idx_job_skills_skill_id` | `(skill_id)` | Reverse lookup jobs by skill |
| `job_source_records` | `idx_job_source_records_job_id` | `(job_id)` | Provenance & observation tracking |
| `job_matches` | `uq_job_matches_user_job_latest` | `(user_id, job_id) WHERE is_latest = TRUE` | One active match per user-job while keeping history |
| `job_matches` | `idx_job_matches_user_latest_score` | `(user_id, match_score DESC) WHERE is_latest = TRUE` | Top-N personalized match feed |
| `job_matches` | `idx_job_matches_stale` | `(is_stale) WHERE is_stale = TRUE AND is_latest = TRUE` | Partial index for rescoring queue |
| `applications` | `idx_applications_user_status` | `(user_id, status)` | Approval queue & tracker views |
| `application_events` | `idx_app_events_app_occurred` | `(application_id, occurred_at)` | Chronological timeline |
| `notifications` | `idx_notifications_user_unread` | `(user_id, is_read, created_at DESC)` | Unread notification badge/feed |
| `notification_delivery_logs` | `idx_notif_delivery_retry` | `(delivery_status, next_retry_at)` | Retry worker polling |

### Scalability & Tradeoffs
- **Scale Target**: 500+ companies, 10k–100k active/historical jobs, multiple sources per company, thousands of candidates, frequent discovery runs. Single-node PostgreSQL 18 handles this comfortably without partitioning or sharding.
- **Write vs. Read Tradeoff**: `jobs` and `job_source_records` are write-heavy during discovery runs; keeping indexes focused on deduplication keys and active feed queries avoids unnecessary B-tree maintenance overhead. Partial index `idx_job_matches_stale` keeps the rescoring queue index tiny.

---

## 4. Application State Machine

`PENDING_APPROVAL` -> `APPROVED` (explicit user action) -> `SUBMITTED` -> `INTERVIEW` / `OFFER` / `REJECTED` / `WITHDRAWN`  
Alternative user action: `PENDING_APPROVAL` -> `SKIPPED`

---

## 5. Database Architecture Standards

All future Flyway migrations and JPA entities must adhere to these PostgreSQL standards:

| Standard | Rule / Convention |
| --- | --- |
| **Primary Keys** | Use `UUID` primary keys (`id UUID PRIMARY KEY`), generated by the application (UUIDv4/v7) or `gen_random_uuid()`. |
| **Naming Convention** | Strictly `snake_case` for all tables, columns, indexes, and constraints (e.g., `candidate_profiles`, `created_at`). |
| **UTC Timestamps** | Store all timestamps as `TIMESTAMPTZ` (`TIMESTAMP WITH TIME ZONE`) in UTC. Hibernate is configured with `hibernate.jdbc.time_zone=UTC`. |
| **Audit Timestamps** | Every mutable entity table must include `created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()` and `updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()`. |
| **Foreign Keys** | Always define explicit foreign key constraints named `fk_<table>_<referenced_table>` with an explicit `ON DELETE` policy (`RESTRICT`, `CASCADE`, or `SET NULL`). |
| **Indexes** | Create explicit indexes on foreign keys, frequent filter columns, and sort columns, named `idx_<table>_<column(s)>`. |
| **Unique Constraints** | Enforce business uniqueness at the database level using named constraints `uq_<table>_<column(s)>`. |
| **Nullability** | Explicitly declare `NOT NULL` on all required columns. |
| **Monetary Precision** | Use `NUMERIC(12, 2)` (or `DECIMAL(12, 2)`) for monetary values (e.g., CTC/compensation). Never use `FLOAT` or `DOUBLE PRECISION`. |
| **Transaction Management** | Enforce `spring.jpa.open-in-view=false`. Define `@Transactional` boundaries at the service layer (`@Transactional(readOnly = true)` for queries). |

---

## 6. Flyway Migration Safety & Operations

Flyway is the **exclusive owner** of PostgreSQL schema changes (`spring.jpa.hibernate.ddl-auto=validate`, `spring.flyway.baseline-on-migrate=false`, `spring.flyway.validate-on-migrate=true`, `spring.flyway.out-of-order=false`, `spring.flyway.clean-disabled=true`). Flyway executes before Hibernate schema validation on application startup.

### 6.1 Creating a New Migration
1. Add a new SQL file under `backend/src/main/resources/db/migration/`.
2. Follow the strict versioned naming convention: `V<version>__<description_in_snake_case>.sql` (e.g., `V2__create_users_table.sql`).
3. **Never edit an already-applied migration.** Changing an applied file alters its checksum and fails Flyway validation. Always create a new versioned migration for schema changes.

### 6.2 Applying & Validating Migrations
- Migrations run and validate automatically when `backend/` starts against PostgreSQL (`dev` profile) or H2 (`test` profile).
- Hibernate (`ddl-auto=validate`) verifies JPA entity mappings against the migrated schema immediately after Flyway completes.
- Current migrations: `V1`–`V11`, `V13` (`refresh_tokens` family rotation), `V14` (`user_profiles`, `educations`, `projects` onboarding & detail columns), `V15` (company discovery registry, ATS detection metadata, and source health tracking), `V16` (job collection infrastructure), and `V17` (`resume_parse_results`) under `db/migration/`, plus PostgreSQL-only `V12` under `db/postgresql/`.

### 6.3 Inspecting Migration History
Query the `flyway_schema_history` table in PostgreSQL:
```sql
SELECT installed_rank, version, description, type, script, checksum, installed_on, execution_time, success
FROM public.flyway_schema_history
ORDER BY installed_rank;
```

### 6.4 Handling Failed Migrations Safely
1. **Never run `DROP DATABASE`, `DROP SCHEMA`, or `flyway clean`**.
2. Inspect the failure reason in application logs and query `public.flyway_schema_history` for rows with `success = false`.
3. Because PostgreSQL supports transactional DDL, a failed migration statement typically rolls back cleanly while leaving a `success = false` record in `flyway_schema_history`.
4. Fix the SQL in the **unapplied/failed** migration file (only if it has never succeeded in any shared/production environment), run Flyway `repair` (or remove the failed history row in local dev if rolled back cleanly), and restart the application to re-apply and validate.
5. If a migration succeeded (`success = true`) but had a logical/schema defect, leave it untouched and create a new `V<next>__...sql` migration to correct it.

---

## Task 1.7 Extensions (`V16__add_job_collection_infrastructure.sql`)
- **`job_collection_runs`**: Tracks per-source collection executions (`trigger_type`, `status`, `started_at`, `finished_at`, counters, `error_category`, `error_summary`) with index `idx_job_collection_runs_source_started`.
- **`job_source_records`**: Extended with `raw_payload` (`TEXT NOT NULL`), `processing_status`, `processing_error_category`, `dedup_decision`, `dedup_evidence`, and `collection_run_id` FK.
- **`jobs.employment_type`**: Extended `chk_jobs_employment_type` to include `PART_TIME`, `TEMPORARY`, and `UNKNOWN`.
