# Decision Log — PlacementPilot AI

This document records significant architectural, technology, and process decisions (ADRs) for PlacementPilot AI.

---

## ADR-001: Modular Multi-Service Architecture
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Separate the system into four top-level components: `frontend/` (React), `backend/` (Java 21 + Spring Boot), `ai-service/` (Python FastAPI), and `job-discovery/` (independent Python engine).
- **Rationale**: Allows Java/Spring Boot to handle transactional integrity, security, and orchestration while leveraging Python's ecosystem for AI/NLP matching and web scraping/ATS discovery.

## ADR-002: Single Database Owner (`backend/`)
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Only `backend/` may directly connect to and migrate the PostgreSQL database. `ai-service/` and `job-discovery/` communicate exclusively via `backend/` internal APIs.
- **Rationale**: Prevents schema coupling across services, centralizes authorization/validation, and simplifies data auditing.

## ADR-003: Mandatory Human-in-the-Loop Application Approval
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: No job application may be submitted without explicit user approval.
- **Rationale**: Protects candidate reputation, prevents spam/erroneous submissions, and ensures candidates remain in full control of where and how their profile is submitted.

## ADR-004: Initial Market & Role Focus (India, 500 Companies)
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Focus initial coverage on 500 companies hiring in the Indian market across SDE / Software Engineer, Java Backend Developer, Full Stack Developer, Software Engineering Intern, and Graduate Engineer Trainee roles.
- **Rationale**: Constrains initial discovery scope to a high-signal, verifiable set of employers and roles before scaling further.

## ADR-005: Agent-Independent Governance (`AGENTS.md`)
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Maintain a universal `AGENTS.md` at the repository root and phase-gated tracking in `docs/TASK_TRACKER.md`.
- **Rationale**: Ensures consistent, safe, and verifiable behavior regardless of which AI coding agent is used.

## ADR-006: Flyway Exclusive Schema Ownership & PostgreSQL Standards
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Configure Flyway as the exclusive schema migration owner with `baseline-on-migrate=false`, `validate-on-migrate=true`, `out-of-order=false`, `clean-disabled=true`, and Hibernate `ddl-auto=validate`. Standardize on UUID primary keys, `snake_case` naming, UTC `TIMESTAMPTZ`, `NUMERIC(12, 2)` for monetary values, and `open-in-view=false`.
- **Rationale**: Prevents accidental skipping of `V1` migrations, blocks destructive `clean` operations, guarantees schema-entity parity on startup, and enforces consistent PostgreSQL data modeling across phases.

## ADR-007: Coarse-Grained RBAC Without Premature Permissions Table
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Model authentication & authorization with `users`, `roles`, `user_roles`, and `refresh_tokens`, omitting `permissions` / `role_permissions` in Phase 1–2.
- **Rationale**: Initial platform roles (`CANDIDATE`, `ADMIN`) are well served by role-based Spring Security checks; fine-grained permissions can be added later without breaking existing tables.

## ADR-008: Multi-Source Job Deduplication & Provenance (`jobs` + `job_source_records`)
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Separate canonical job openings (`jobs`) from source-specific observations (`job_source_records` + `job_sources`), deduplicating via `(job_source_id, external_job_id)`, `canonical_url_hash`, and `(company_id, dedup_fingerprint)`.
- **Rationale**: Prevents duplicate job listings when the same opening appears on a company career page, ATS feed, and aggregator, while preserving full source provenance and supporting expiration/repost detection.

## ADR-009: Relational Normalization Over CSV/JSONB for Core Attributes
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Normalize skills (`skills`, `user_skills`, `job_skills`), locations (`preferred_locations`, `job_locations`), roles (`preferred_roles`, `company_tags`), and candidate history (`educations`, `work_experiences`, `projects`) into relational tables instead of comma-separated strings or `JSONB`.
- **Rationale**: Enables B-tree indexing, foreign-key integrity, and SQL filtering without JSONB query complexity.

## ADR-010: Match Explanation Separation & Staleness Flagging
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Store lightweight numeric/boolean match scores in `job_matches` with an `is_stale` flag, and isolate large explanation text in 1:1 `match_explanations`.
- **Rationale**: Keeps candidate match feed queries fast while supporting asynchronous rescoring when profiles or jobs change.

## ADR-011: Human-in-the-Loop Application Uniqueness & Immutable Event Log
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Enforce `UNIQUE (user_id, job_id)` on `applications` and record every state transition in append-only `application_events`.
- **Rationale**: Prevents accidental duplicate applications and provides an auditable trail proving explicit user approval before submission.

## ADR-012: Hybrid Resume Storage Abstraction (`LOCAL` Dev / `S3` Prod)
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Store only resume metadata (`storage_provider`, `storage_key`, `file_name`, `content_type`, `file_size_bytes`, `checksum_sha256`, `uploaded_at`) in PostgreSQL `resumes` and abstract binary storage behind a `ResumeStorageService` interface supporting `LOCAL` filesystem (dev) and `S3`-compatible object storage (prod).
- **Rationale**: Prevents database bloat from binary blobs while allowing seamless environment switching without altering resume business logic.

## ADR-013: 72-Hour Controlled Job Expiration & Repost History Separation
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Use a 72-hour staleness threshold based solely on successful source observations (`last_seen_at`), run expiration via a controlled lifecycle process, and track reposts via `repost_count` and `last_reposted_at` while keeping `jobs.status` strictly to lifecycle states (`ACTIVE`, `EXPIRED`, `CLOSED`).
- **Rationale**: Prevents transient crawler failures from prematurely expiring active jobs and avoids conflating lifecycle state with repost history.

## ADR-014: Per-User IANA Notification Timezone (`Asia/Kolkata` Default)
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Add `timezone` (`VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata'`) to `notification_preferences` for evaluating quiet hours and scheduled notifications, while persisting all event timestamps as UTC `TIMESTAMPTZ`.
- **Rationale**: Serves the primary Indian candidate market accurately out of the box while remaining configurable for any IANA timezone and keeping UTC consistency in the database.

## ADR-015: Immutable Match History (`is_latest`) & Decoupled Application References
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Retain historical `job_matches` rows across rescoring/algorithm versions using `is_latest` with a partial unique index `uq_job_matches_user_job_latest` (`WHERE is_latest = TRUE`), and keep `applications.job_match_id` as an optional reference to the originating match snapshot.
- **Rationale**: Preserves algorithm version auditability and ensures rescoring never mutates or invalidates existing application records.

## ADR-016: JJWT 0.12.6 & Refresh-Token Family Rotation (`V13`)
- **Date**: 2026-12-10
- **Status**: Accepted
- **Decision**: Add `io.jsonwebtoken:jjwt-*` (`0.12.6`) for HS256 JWT access tokens and add `token_family_id` + `replaced_by_token_id` to `refresh_tokens` via `V13__add_refresh_token_family_and_rotation.sql` with pessimistic locking (`PESSIMISTIC_WRITE`) for rotation and family-wide reuse revocation.
- **Rationale**: `V2` lacked `token_family_id` and replacement lineage; adding them in `V13` enables atomic single-use refresh-token rotation and automatic revocation of compromised token families without modifying `V1`–`V12`.

### ADR-012: Discovery Registry Extensions, SSRF Guard, and Source Health Separation (Task 1.6)
- **Decision**: Added forward-only migration `V15` extending `companies`, `company_sources`, and `job_sources` with `ICIMS`/`WORKABLE`/`TALEO` support, normalized name matching, manual override protection, ATS confidence/evidence, and source health/scheduling metrics.
- **Rationale**: Preserves `V1`–`V14` immutability while supporting idempotent CSV seed imports, SSRF-safe careers verification, modular ATS rules, and keeping source health failures strictly decoupled from canonical job expiration.

## ADR-017: Job Collection Engine, V16 Migration, and Lifecycle Isolation (Task 1.7)
- **Date**: 2026-12-11
- **Status**: Accepted
- **Decision**: Added forward-only migration `V16__add_job_collection_infrastructure.sql` introducing `job_collection_runs`, extending `job_source_records` (`raw_payload` TEXT, `processing_status`, `processing_error_category`, `dedup_decision`, `dedup_evidence`, `collection_run_id`), and extending `jobs.employment_type` (`PART_TIME`, `TEMPORARY`, `UNKNOWN`). Executed provider HTTP fetches outside DB transactions via a DNS-pinned SSRF-safe `ProviderHttpClient` and persisted each job item in a short `REQUIRES_NEW` transaction.
- **Rationale**: Preserves `V1`–`V15` immutability, keeps H2 `MODE=PostgreSQL` and PostgreSQL 18 schema parity, prevents long-running transactions across network I/O, and guarantees failed or partial collection runs never expire canonical jobs.

## ADR-018: Single-Instance Collection Ownership, Stale-Run Recovery, and Eligibility Uncertainty (Task 1.8)
- **Date**: 2026-12-24
- **Status**: Accepted
- **Decision**: Document the Phase 1 single-instance deployment assumption for `JobCollectionOrchestrator.activeSourceIds` (an in-memory `ConcurrentHashMap` set that does not coordinate across multiple backend instances) and `ProviderRateLimiter`; add automatic startup recovery (`ApplicationReadyEvent` via `JobCollectionRecoveryService.recoverOrphanedRunsOnStartup`) and periodic stale-run recovery (`recoverStaleRunsPeriodically` every `15` minutes via `app.discovery.collection.stale-run-recovery-interval-ms`, gated by `stale-run-recovery-enabled`) using a configurable `45`-minute stale-run timeout (`app.discovery.collection.stale-run-timeout-minutes`) to mark orphaned `RUNNING` runs as `FAILED (INTERRUPTED)`. Expose personalized preference filtering via `GET /api/v1/jobs/eligible` without a `V17` migration, representing missing optional job data (`salary`, `experience`, `workMode`) as `PARTIAL_UNKNOWN` instead of fabricating values or excluding relevant jobs.
- **Rationale & Limitations**: Prevents collection runs from staying stuck in `RUNNING` after executor rejections, runtime errors, or restarts, while keeping Phase 1 schema (`V1`–`V16`) unchanged and separating deterministic preference eligibility from future AI resume matching. **Limitation**: `activeSourceIds` is an in-JVM lock only and does not coordinate multiple backend instances; multi-instance horizontal scaling in a later phase will require replacing `activeSourceIds` with a DB-backed lease migration.

## ADR-019: Stateless Python AI Resume Parsing, `V17` Separation, and Zero Profile Overwrite (Task 1.9)
- **Date**: 2026-12-24
- **Status**: Accepted
- **Decision**: Initialize `ai-service/` (FastAPI, Pydantic, `python-multipart`, `pypdf`, `python-docx`, `pytest`, `httpx`) as a stateless, local-only parser exposed at `POST /internal/v1/resume/parse` behind `X-Service-Key` authentication. Persist structured parse snapshots in `resume_parse_results` via forward-only `V17__add_resume_parse_results.sql` (`TEXT` JSON columns for H2 `MODE=PostgreSQL` and PostgreSQL 18 parity), triggered explicitly via `POST /api/v1/profile/resume/{id}/parse` and retrieved via `GET /api/v1/profile/resume/{id}/parsed`. Legacy `.doc` uploads remain supported for storage but return `UNSUPPORTED_FORMAT_FOR_PARSING` (`FAILED`) on parse without altering the stored resume or candidate profile tables.
- **Rationale**: Preserves `backend/` as the sole PostgreSQL and storage owner (`ADR-002`), keeps resume upload independent of `ai-service/` availability, avoids third-party data transmission, and prevents automated parsing from silently overwriting candidate-entered `user_profiles`, `educations`, `work_experiences`, `projects`, or `user_skills`.

## ADR-020: Deterministic Explainable Resume-to-Job Matching & `V18` Metadata (Task 1.10)
- **Date**: 2026-12-24
- **Status**: Accepted
- **Decision**: Implement `POST /internal/v1/match/score` in the stateless `ai-service/` (`v1.0.0-deterministic`) with no external LLM, embedding API, or database access. Add forward-only migration `V18__add_match_explainability_and_confidence.sql` adding `confidence_level`, `data_completeness_score`, `resume_id`, and `resume_parse_result_id` to `job_matches`, and `details_json` (`TEXT`) to `match_explanations`. Compute weighted factor scores over **known** factors only (`SKILLS`: 55% [80% required / 20% preferred], `ROLE`: 20%, `EXPERIENCE`: 15%, `LOCATION_WORK_MODE`: 10%), returning `UNKNOWN` for missing data and adjusting `dataCompletenessScore` and `confidenceLevel` (`HIGH`/`MEDIUM`/`LOW`). Preserve historical snapshots via `is_latest` (`uq_job_matches_user_job_latest`) and flag prior latest rows `is_stale=true` on resume re-parse or job updates.
- **Rationale**: Guarantees deterministic, auditable, privacy-preserving matching (`backend/` sends only structured attributes, never PII/raw resume text), keeps Task 1.8 preference eligibility separate from resume match scores, and prevents incomplete data from appearing artificially precise.

## ADR-021: Automatic Job Matching Engine, Input Fingerprinting, and Separate Qualification Gate (Task 1.11)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Add forward-only migration `V19__add_automatic_job_matching.sql` extending `job_matches` (`input_fingerprint`, `qualification_status`, `qualification_reason`) and introducing `auto_match_evaluations` (1 row per `(user_id, job_id)` for idempotency, bounded retry backoff, and restart recovery). Keep scheduling disabled by default (`app.matching.auto.enabled=false`). Compute a deterministic SHA-256 input fingerprint excluding routine collection metadata (`lastSeenAt`). Revalidate job status and input fingerprint after external AI HTTP calls (outside DB TX) to discard obsolete results as `SUPERSEDED`. Evaluate future-alert suitability via `MatchQualityEvaluator` separately from raw `matchScore`.
- **Rationale**: Prevents redundant AI calls and duplicate matches, protects against race conditions when resumes or jobs change mid-flight, stops low-confidence/incomplete/incompatible high raw scores from qualifying for alerts, and avoids introducing unapproved infrastructure (Kafka/Redis/Quartz).

## ADR-022: Notification Orchestration, Idempotency Key Design, and Quiet-Hours Deferral (Task 1.12)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Extend existing `V11` tables via forward-only `V20__add_notification_orchestration_fields.sql` rather than introducing parallel tables. Key logical notifications strictly on `(userId, jobId[, repostCount])`—never `jobMatchId`—and enforce uniqueness per `(notification_id, channel)` in `notification_delivery_logs`. Defer external channel records during quiet hours (`[start, end)` in user IANA timezone, default `Asia/Kolkata`) or when `immediateEnabled = false` using `DEFERRED` + `scheduled_for`, and revalidate user/job/match/channel state before promoting `DEFERRED` to `PENDING` or cancelling stale records (`CANCELLED`). Keep orchestration disabled by default (`app.notifications.orchestration.enabled=false`).
- **Rationale**: Guarantees candidates never receive duplicate alerts due to rescoring, resume re-parsing, or scheduler reruns; ensures disabled channels and expired jobs are cancelled before dispatch; and prepares clean delivery-ready records for future Gmail/WhatsApp integration without sending external messages yet.

## ADR-023: Gmail API OAuth 2.0 Adapter, DB Claiming, and Ambiguous Outcome Handling (Task 1.13)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Implement Gmail API `users.messages.send` using existing Spring Boot `RestClient` and Java 21 `Base64` (zero new dependencies) with send-only OAuth 2.0 scope (`https://www.googleapis.com/auth/gmail.send`). Add forward-only `V21__add_email_delivery_claiming_and_states.sql` adding `locked_at`, `locked_by`, `submission_started_at`, and `PROCESSING`/`UNKNOWN_OUTCOME` statuses. Claim rows atomically in DB before invoking Gmail outside any transaction. Mark `submission_started_at` prior to HTTP submission so post-submit timeouts/crashes transition to `UNKNOWN_OUTCOME` instead of blindly retrying and risking duplicate emails. Default to `enabled=false` and `dryRun=true`.
- **Rationale**: Keeps credentials minimal and outside Git, prevents concurrent duplicate sends across workers, handles Gmail's lack of custom `Message-ID` idempotency safely, and avoids adding unapproved external libraries.

## ADR-024: Extensible Provider Categories & Source Authority Policy (Task 1.18.1 & 1.18.2)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Extend `JobSourceAdapter` and `AdapterRegistry` with `ProviderCategory` (`COMPANY_CAREER_PORTAL`, `COMPANY_ATS`, `AGGREGATOR`, `OTHER`), `ProviderDescriptor`, and `requiresCompanyTenant()` so multi-company aggregators no longer require fabricated tenant identifiers. Add per-provider `JobCollectionProperties.ProviderSettings` defaulting new providers to `enabled=false`. Add `SourceAuthorityPolicy` enforcing `COMPANY_CAREER_PORTAL (1) > COMPANY_ATS (2) > AGGREGATOR (3) > OTHER (4)` for URL/field conflict resolution, and extend `JobFingerprintService` tracking-param stripping without modifying existing database migrations (`V1`–`V21`).
- **Rationale**: Allows onboarding new ATS boards and authorized aggregators without changing orchestration, matching, notification, or Gmail delivery code, while keeping cross-source provenance and official application links intact.

## ADR-025: Human-in-the-Loop Application Tracking, Historical Snapshots & `V22` Career Tables (Task 1.16)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Extend the existing `applications` and `application_events` tables via forward-only `V22__add_application_tracking_lifecycle_and_career_tables.sql` with a 13-status lifecycle, `resume_id` FK (`ON DELETE SET NULL`), metadata, and lightweight historical snapshot columns (`snapshot_*`), plus new tables `saved_jobs`, `application_interview_rounds`, `application_recruiters`, and `application_offers`. Enforce transitions centrally in `ApplicationLifecyclePolicy` (allowing realistic skipped stages and requiring a non-blank audit comment for `correction=true`). Decouple bookmarks (`saved_jobs`) from application records and keep external submission strictly manual via `POST /api/v1/applications/{id}/mark-applied`. Compute funnel conversion rates from immutable `application_events`.
- **Rationale**: Prevents accidental or automated submission, preserves accurate historical application context even when jobs or resumes change later, avoids duplicating large resume binaries, and provides reliable user-scoped career analytics without adding new dependencies.

## ADR-026: Strict Submission Snapshots, Explicit-Milestone Analytics & API Readiness (Task 1.16.1)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Re-resolve matching evidence strictly for `(userId, jobId, resumeId)` whenever an application transitions into `SUBMITTED` (clearing match fields to `null` when unavailable) and lock `resumeId` on ordinary metadata updates post-submission. Compute analytics conversion rates strictly over submitted applications (`applied_at IS NOT NULL`) using **only** explicitly recorded milestones (`SHORTLISTED`, `INTERVIEW`, `OFFER*`), and exclude undecided offers from `offerAcceptanceRate`. Expose validated, bounded search/filter/sort parameters on `GET /api/v1/applications` using `EXISTS` subqueries to prevent join duplicates. Document the verified backend contract in `docs/FRONTEND_API_CONTRACT.md` without modifying `V1`–`V22`.
- **Rationale**: Eliminates stale cross-resume score attribution, prevents inflated funnel metrics when stages are skipped or offers remain undecided, guarantees deterministic pagination for the upcoming React UI, and defers CORS allowlisting cleanly to frontend integration (`Task 1.17.1`).

## ADR-027: Black-First Frontend Foundation with Zero Extra UI/Motion Dependencies (Task 1.17.1)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Initialize `frontend/` with React 19, TypeScript 5.7 (strict mode), and Vite 6 (`react`, `react-dom` runtime dependencies only). Implement the `#000000` black-first design system, semantic CSS tokens, iPhone-inspired spring motion curves, selective CSS perspective tilt cards (`TiltCard`), animated SVG match ring (`MatchRing`), original geometric brand mark (`JobPilotMark`), accessible overlays, and responsive navigation shell using native CSS, inline SVGs, and React state/hooks. Configure `/api` dev proxy to `http://localhost:8080`.
- **Rationale**: Keeps the initial production bundle ultra-lightweight (`25.78 kB` CSS / `253.22 kB` JS raw, `~83 kB` gzipped), avoids unapproved UI/icon/animation/3D packages, guarantees `prefers-reduced-motion` and touch safety, and gives the owner a realistic synthetic preview to approve before implementing auth and feature pages in `Task 1.17.2`.

## ADR-028: In-Memory JWT Auth, Single-Flight Refresh & Relative `/api` Proxy (Task 1.17.2)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Keep all frontend authentication credentials (`accessToken`, `refreshToken`) strictly in memory inside `AuthContext` with a monotonic `generationRef` guard preventing late in-flight responses from restoring logged-out sessions. Use a single-flight refresh bridge (`runSingleFlightRefresh`) in `frontend/src/api/client.ts` to handle concurrent `401` responses cleanly with at most one refresh call. Route local dev API traffic through relative same-origin `/api` requests (Vite proxy → `http://localhost:8080`) and gate the Task 1.17.1 synthetic design preview behind `import.meta.env.DEV && pathname === '/__design-preview'`. Implement routing via a lightweight History API hook (`usePathname`) with zero extra dependencies.
- **Rationale**: Eliminates token exposure in `localStorage`/`sessionStorage`, avoids CORS misconfiguration in local dev, guarantees production builds contain zero synthetic candidate data, and preserves server-side onboarding state so returning users resume seamlessly.

## ADR-029: Email-Only Login Security Notifications & Aggregated Dashboard Summary (Task 1.17.3)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Emit `LoginSucceededEvent` strictly after `POST /api/v1/auth/login` commits (`@TransactionalEventListener(AFTER_COMMIT)`), persisting `NotificationType.SYSTEM_ALERT` with `inAppVisible = false` and per-login key `LOGIN_SUCCESS:<userId>:<eventId>` inside the existing `notifications`/`notification_delivery_logs` tables (zero schema change). Gate behind independent `app.notifications.login-email.enabled=false` plus global Gmail safety flags, `ACTIVE` account, and `emailVerified = true`. Route `LOGIN_SUCCESS:` rows in `EmailDeliveryWorkerService` through `LoginEmailTemplateRenderer` (white-background HTML + plain text, conservative UA labels, zero raw UA/IP/tokens). Add `GET /api/v1/dashboard/summary` to deliver strictly user-scoped server aggregates to `/overview`.
- **Rationale**: Protects account security without coupling login latency to Gmail availability, keeps job alert feeds clean, prevents unverified/spam delivery, and eliminates frontend count calculations over partial pages.

## ADR-030: Digest-Only Email Verification Tokens & Extensible Custom Preferred Roles (`V23`, Task 1.17.3.1)
- **Date**: 2026-12-27
- **Status**: Accepted
- **Decision**: Add forward-only `V23__add_email_verification_and_custom_roles.sql` creating `email_verification_tokens` (SHA-256 digest only, 24h TTL, single-use, 60s resend cooldown, `POST`-only confirm) and extending `preferred_roles` with nullable `role_category` and `custom_role_label VARCHAR(120)` constrained by `chk_preferred_roles_identity`. Exempt `LOGIN_SUCCESS:` `SYSTEM_ALERT` rows from `JOB_INACTIVE` cancellation during revalidation. Prioritize `JobPreference.minMatchScore` (including explicit `0%`) over default `NotificationPreference.minMatchScore`.
- **Rationale**: Enables existing unverified users to verify safely without leaking tokens or auto-verifying on HTTP `GET`, protects login security notifications from job-centric revalidation, and supports flexible searchable role preferences while preserving 100% backward compatibility with the 5 canonical `RoleCategory` values.
