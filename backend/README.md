# Backend Core (`backend/`)

> [!NOTE]
> Status: **Not Initialized** (Phase 0). Do not initialize Spring Boot or install dependencies until Phase 1.

## Planned Stack
- **Language**: Java 21
- **Framework**: Spring Boot
- **Database**: PostgreSQL (sole schema owner)

## Planned Responsibilities
- Public REST API (`/api/v1/*`) for authentication, candidate profiles, job matches, approval workflows, and notification preferences.
- Internal REST API (`/internal/v1/*`) for idempotent job ingestion from `job-discovery/`.
- Orchestration of AI matching calls to `ai-service/` and notifications via Gmail and WhatsApp adapters.
- Enforcement of mandatory user approval prior to any application submission.
