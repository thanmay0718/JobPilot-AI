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
