# Task Tracker — PlacementPilot AI

> [!IMPORTANT]
> Coding agents must only work on the currently assigned task and must never automatically start the next phase or task without explicit user approval.

---

## Phase 0: Project Foundation (DONE)

| Task ID | Task Name | Status | Notes |
| --- | --- | --- | --- |
| 0.1 | Repository Initialization and Documentation | DONE | Folder structure, `AGENTS.md`, `docs/`, `.gitignore`, `.editorconfig` verified |
| 0.2 | Environment & Local Tooling Specification | DONE | Local environment inspected; readiness & warnings documented in `docs/DEVELOPMENT_ENVIRONMENT.md` |
| 0.3 | Target 500 Companies Seed List Specification | DONE | Curation strategy, 16-field CSV schema, verification policy, and ATS metadata defined in `docs/COMPANY_SEED_SPECIFICATION.md` |

---

## Phase 1: Backend Foundation (IN PROGRESS)

| Task ID | Task Name | Status | Notes |
| --- | --- | --- | --- |
| 1.1 | Spring Boot Project Skeleton & Health/OpenAPI | DONE | Java 21, Spring Boot 3.4.3, Swagger UI, Actuator, Security baseline |
| 1.2 | PostgreSQL Database Foundation & Flyway Configuration | DONE | Flyway (`baseline-on-migrate=false`, `validate-on-migrate=true`), HikariCP, PostgreSQL `placementpilot` UTF-8 verified, DB standards & migration safety documented |
| 1.3 (Stage A) | Complete Database Schema Design & Documentation | DONE | 30-table schema, ER diagram, data dictionary, hybrid resume storage (`LOCAL`/`S3`), 72h job expiration & repost history, `Asia/Kolkata` timezone, and match history finalized |
| 1.3 (Stage B) | Database Schema Implementation (Entities, Repos, Flyway Migrations) | APPROVED / COMPLETED | Flyway `V2`–`V11` + PostgreSQL-only `V12`, 30 JPA entities, 30 repositories, `ResumeStorageService` (`LOCAL`), 72h expiration/repost & `ZoneId` rules, 18 tests passing, live PostgreSQL 18 validated |
| 1.4 | Authentication & Authorization Implementation | DONE | JJWT `0.12.6`, BCrypt, `V13` refresh-token family rotation & reuse detection, `AuthController` (`/register`, `/login`, `/refresh`, `/logout`, `/logout-all`, `/me`), RBAC, 25 tests passing |
| 1.5 | Candidate Profile & Onboarding APIs | DONE | `V14` forward-only migration, Profile/Education/Experience/Projects/Skills/Resume/Preferences/Onboarding REST APIs, `ProfileCompletionService`, streaming structural resume validation (`ResumeDocumentValidator`) & safe deletion ordering, strict `CustomUserDetails` ownership isolation, 45 tests passing, live PostgreSQL 18 verified |
| 1.6 | Job Discovery Source Registry & Company Integration | DONE | `V15` forward-only migration, `CompanyRegistryService`, 16-column RFC 4180 `CompanySeedImporterService` (dry-run & idempotent), SSRF-safe `CareersUrlVerificationService`, modular `AtsDetectionService` (10 providers), `JobSourceRegistryService`, `SourceHealthService`, `ADMIN` RBAC APIs, 64 tests passing, live PostgreSQL 18 verified (500-company seed CSV not yet supplied in repo) |
| 1.7 | Actual Job Collection Engine | DONE | `V16` forward-only migration, modular `JobSourceAdapter`s (Greenhouse, Lever, Ashby), SSRF-safe `JdkPinnedProviderHttpClient`, `ProviderRateLimiter`, `JobIngestionService` (raw JSON preservation), `JobNormalizationService`, 3-level `JobDeduplicationService` + repost handling, `JobCollectionService`, 72h `JobLifecycleService`, `JobCollectionOrchestrator` + `JobDiscoveryScheduler`, Admin & User Job Discovery APIs, 86 tests passing, live PostgreSQL 18 & Swagger verified |
| 1.8 | Verified Job Discovery & Personalized Job Filtering | DONE | Collection reliability hardening (`ENQUEUE_FAILED`, `UNEXPECTED_ERROR`, `JobCollectionRecoveryService` startup + periodic `15m`/`45m` stale-run recovery; single-instance in-memory lock), idempotent `JobSource` provisioning (`POST /api/v1/admin/job-sources/provision-verified`), `LocationNormalizer`, personalized `GET /api/v1/jobs/eligible` (`CONFIRMED` vs `PARTIAL_UNKNOWN`), 14-company pilot CSV (`docs/seeds/pilot_companies_india.csv`: 10 `VERIFIED`, 4 `PENDING_VERIFICATION`). Live PostgreSQL 18.3 verified (`scheduler-enabled=false`): 14 companies imported, 6 verified ATS sources passed SSRF-safe check & provisioned idempotently, `GREENHOUSE_GROWW` collected twice (`8` created -> `0` created / `8` updated, `SAME_SOURCE_OBSERVATION`), `GET /api/v1/jobs/eligible` returned `8` `ACTIVE` jobs (`PARTIAL_UNKNOWN`). `99` H2 tests passing pre-1.9 (`105` total with 1.9). |
| 1.9 | Resume Intelligence: Structured Resume Parsing | DONE | `V17` forward-only migration (`resume_parse_results`), stateless `ai-service/` (`POST /internal/v1/resume/parse`, `X-Service-Key`, in-memory `pypdf`/`python-docx` parsing, explicit missing/ambiguous fields, legacy `.doc` `UNSUPPORTED_FORMAT_FOR_PARSING`), `AiResumeParserClient`, `ResumeParsingService`, `POST /api/v1/profile/resume/{id}/parse` & `GET /api/v1/profile/resume/{id}/parsed` (strict ownership, zero profile overwrite). `7` `pytest` tests passing in `ai-service/`, `105` tests passing on H2 `MODE=PostgreSQL` in `backend/`. Live PostgreSQL 18.3 verified: Flyway applied `V17` cleanly (`V1`–`V16` unchanged), Hibernate `validate` passed, synthetic PDF parsed & persisted (`PARSED`, `HIGH`, `3` mo), legacy `.doc` failed non-destructively (`UNSUPPORTED_FORMAT_FOR_PARSING`, still downloadable `200`), cross-user `404`, manual education untouched. |
| 1.10 | Explainable Resume-to-Job Matching | DONE | Forward-only `V18__add_match_explainability_and_confidence.sql` (`confidence_level`, `data_completeness_score`, `resume_id`, `resume_parse_result_id` on `job_matches`; `details_json` on `match_explanations`), stateless `ai-service/` `POST /internal/v1/match/score` (`v1.0.0-deterministic`, skill alias normalization, separate required/preferred matching `55%` [80/20], role `20%`, experience `15%`, location/work-mode `10%`, unknown-factor exclusion + confidence/completeness tracking, non-judgmental explanations, no PII in logs), `AiMatchingClient`, `JobMatchingService` (read/write `TransactionTemplate`, AI HTTP call outside DB TX, `409` on concurrent `uq_job_matches_user_job_latest`), `MatchController` (`/api/v1/matches/*`, strict ownership, history preserved via `is_latest`), `GlobalExceptionHandler` `400` on invalid UUID, stale-match flagging in `ResumeParsingService` on re-parse. Hardened & audited in [TASK_1_10_IMPLEMENTATION_AUDIT.md](TASK_1_10_IMPLEMENTATION_AUDIT.md): fixed `RemotePreference.HYBRID` enum mismatch in `matching_engine.py`, `MethodArgumentTypeMismatchException` `400` mapping, DB-TX wrapping around AI call, and H2 test isolation in `JobMatchingIntegrationTest`. Verified: `17 passed` in `ai-service/` (`pytest -v`), `111` tests (`0` failures, `0` errors, `0` skipped) on H2 `MODE=PostgreSQL` in `backend/`, and **live PostgreSQL 18.3** (`V18` applied cleanly, `V1`–`V17` intact, Hibernate `validate` & `/actuator/health` UP, CHECK/FK/partial-unique constraints verified via rolled-back TX). |
| 1.11 | Automatic Job Matching Engine | DONE | Forward-only `V19__add_automatic_job_matching.sql` (`input_fingerprint`, `qualification_status`, `qualification_reason` on `job_matches`; `auto_match_evaluations` table for idempotency, retries, and restart recovery). Added `AutoMatchingProperties` (`app.matching.auto.enabled=false` default), `MatchInputFingerprintService` (SHA-256 over normalized candidate/job/resume/algo inputs, excluding `lastSeenAt`), `MatchQualityEvaluator` (9 outcomes separating raw score from alert eligibility), `AutoMatchingService` (reusing `JobQueryService.findEligibleJobIds`, AI HTTP outside DB TX, exponential retry backoff, stale-result revalidation discarding obsolete results as `SUPERSEDED`), and `AutoMatchingScheduler` (overlap guard + startup recovery). Added stale-match hooks in `JobCollectionService` (material changes only), `ProfileService`, `UserSkillService`, and `JobPreferenceService`. Verified: `17 passed` in `ai-service/`, **`135` tests (`0` failures, `0` errors, `0` skipped)** on H2 `MODE=PostgreSQL` in `backend/`, and **live PostgreSQL 18.3** (`V19` applied in `0.148s`, Hibernate `validate` & `/actuator/health` UP). Documented in [AUTOMATIC_JOB_MATCHING.md](AUTOMATIC_JOB_MATCHING.md) & [TASK_1_11_IMPLEMENTATION_AUDIT.md](TASK_1_11_IMPLEMENTATION_AUDIT.md). |

---

## Upcoming Phases

| Phase | Name | Status |
| --- | --- | --- |
| Phase 2 | Authentication and User Profiles | NOT STARTED |
| Phase 3 | Company Discovery Engine | NOT STARTED |
| Phase 4 | ATS Detection Engine | NOT STARTED |
| Phase 5 | Job Collection Engine | NOT STARTED |
| Phase 6 | Job Normalization and Deduplication | NOT STARTED |
| Phase 7 | AI Job Matching Engine | NOT STARTED |
| Phase 8 | Agent Orchestration | NOT STARTED |
| Phase 9 | Notification System | NOT STARTED |
| Phase 10 | React Frontend | NOT STARTED |
| Phase 11 | Application Tracking | NOT STARTED |
| Phase 12 | Integration and Production Testing | NOT STARTED |
