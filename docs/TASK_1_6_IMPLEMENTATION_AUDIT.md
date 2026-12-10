# Task 1.6 — Pre-Implementation Audit: Job Discovery Source Registry & Company Integration

## 1. Existing Schema & Entities Audited
- **`companies`** (`V5__create_company_registry_tables.sql`, `Company.java`, `CompanyRepository.java`):
  - Existing columns: `id`, `slug`, `name`, `official_website`, `normalized_domain`, `careers_url`, `industry`, `description`, `country_code`, `headquarters_location`, `company_size_category`, `verification_status`, `last_verified_at`, `is_active`, `created_at`, `updated_at`.
  - Unique constraints: `uq_companies_slug`, `uq_companies_normalized_domain`.
- **`company_sources`** (`V5`, `CompanySource.java`, `CompanySourceRepository.java`):
  - Existing columns: `id`, `company_id`, `ats_platform`, `ats_tenant_identifier`, `job_source_type`, `source_url`, `is_primary`, `is_active`, `last_crawled_at`, `last_crawl_status`, `created_at`, `updated_at`.
  - Unique constraint: `uq_company_sources_company_url (company_id, source_url)`.
- **`company_tags`** (`V5`, `CompanyTag.java`, `CompanyTagRepository.java`):
  - Supports `SUPPORTED_ROLE`, `SECTOR_TAG`, `HIRING_TIER` with `uq_company_tags_company_type_value`.
- **`job_sources`** (`V6__create_job_sources_and_jobs_tables.sql`, `JobSource.java`, `JobSourceRepository.java`):
  - Existing columns: `id`, `source_code`, `source_name`, `source_category`, `base_url`, `is_active`, `created_at`, `updated_at`.
- **Company Seed Data**:
  - `docs/COMPANY_SEED_SPECIFICATION.md` defines the approved 16-column RFC 4180 CSV schema.
  - **Audit Finding**: No 500-company `.csv` seed file is currently present in the repository. Per project rules, no company seed records or official URLs will be fabricated. The CSV importer will be built strictly against the 16-column specification and tested with sanitized test fixtures.
- **Security**:
  - `SecurityConfig.java` already enforces `/api/v1/admin/**` -> `hasRole("ADMIN")` and `@EnableMethodSecurity` is active for `@PreAuthorize("hasRole('ADMIN')")`.

## 2. Missing Functionality & Required Migration (`V15`)
`V1`–`V14` remain immutable. A forward-only migration `V15__add_discovery_registry_and_health_fields.sql` is required to add:
1. **`companies`**: `normalized_name`, `discovery_priority`, `source_provenance`, `manual_override`, `careers_verification_status`, `careers_last_checked_at`, `careers_check_notes`, plus index on `normalized_name`.
2. **`company_sources`**:
   - Extend `chk_company_sources_ats` to include `ICIMS`, `WORKABLE`, `TALEO`.
   - Add `verification_status`, `health_status`, `ats_confidence`, `ats_confidence_score`, `ats_evidence`, `last_checked_at`, `last_success_at`, `last_failure_at`, `failure_count`, `consecutive_failure_count`, `last_http_status`, `last_error_category`, `last_response_duration_ms`, `source_priority`, `source_provenance`.
3. **`job_sources`**:
   - Add `company_source_id` (FK -> `company_sources.id` ON DELETE SET NULL), `ats_platform`, `source_type`, `discovery_priority`, `rate_limit_per_minute`, `concurrency_limit`, `backoff_seconds`, `health_status`, `last_attempted_at`, `last_success_at`, `last_failure_at`, `failure_count`, `consecutive_failure_count`, `last_http_status`, `last_error`, `last_response_duration_ms`, `source_metadata`.

## 3. Reusable Components
- `BaseAuditEntity`, `BaseCreatedEntity`, `GlobalExceptionHandler`, `ApiErrorResponse`, `BusinessValidationException`, `ResourceConflictException`, `ResourceNotFoundException`.
- `SecurityConfig` (`ADMIN` RBAC), Springdoc OpenAPI, and existing JPA repositories.

## 4. Risks & Assumptions
- **SSRF Risk**: Careers URL verification and ATS detection must validate schemes (`http`/`https` only), resolve DNS, reject loopback/private/link-local/cloud-metadata IPs (`169.254.169.254`, `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`, `127.0.0.0/8`, `::1`, `fc00::/7`, `fe80::/10`), and re-validate every redirect target.
- **500-Company Seed Blocker**: Full 500-company import cannot execute against live DB until the curated CSV file is supplied; admin preview/import endpoints and importer logic are ready to ingest it idempotently.
- **Job Lifecycle Isolation**: Failed source checks update source health only and never touch `jobs.status` or `jobs.last_seen_at`.
