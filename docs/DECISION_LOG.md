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
