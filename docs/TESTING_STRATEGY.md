# Testing Strategy — PlacementPilot AI

This document defines the testing standards required across all PlacementPilot AI components before any task is marked complete.

---

## 1. Testing Pyramid & Scope

### 1.1 Unit Tests
- **Backend (`backend/`)**: JUnit 5 + Mockito for domain logic, state machine transitions (e.g., approval lifecycle), and service-layer rules.
- **Frontend (`frontend/`)**: Vitest / Jest + React Testing Library for component rendering, form validation, and state hooks.
- **AI Service (`ai-service/`)**: `pytest` for scoring functions, skill extraction, and schema validation (with mocked LLM/model calls).
- **Job Discovery (`job-discovery/`)**: `pytest` for HTML/ATS parsers, normalization, and deduplication logic using saved fixture payloads.

### 1.2 Integration Tests
- **Backend + PostgreSQL**: Testcontainers (PostgreSQL) with Spring Boot `@SpringBootTest` to verify repository queries, migrations, and idempotent job ingestion.
- **Service-to-Service**: Contract tests verifying JSON payloads between `backend/` <-> `ai-service/` and `job-discovery/` -> `backend/`.

### 1.3 API Tests
- Verify HTTP status codes, authentication/authorization guards, validation error envelopes, and pagination across all `/api/v1` and `/internal/v1` endpoints.

### 1.4 End-to-End (E2E) Tests
- Playwright (or equivalent) covering critical user journeys:
  1. Candidate onboarding & profile setup.
  2. Viewing matched jobs and skill-gap analysis.
  3. Explicitly approving or skipping a matched job in the approval queue.

### 1.5 Security Testing
- Verify unauthenticated requests to protected routes return `401 Unauthorized`.
- Verify cross-user data isolation (User A cannot read or approve User B's matches/applications).
- Verify internal endpoints reject missing or invalid `X-Service-Key` headers.
- Run dependency vulnerability scans and secret-detection checks in CI; ensure zero secrets in source control or logs.

---

## 2. Verification Rules for Agents

- Every newly implemented feature or bug fix must include tests.
- Agents must run the relevant test commands after their final edit and report exact observed results.
- Mocking external providers (Gmail, WhatsApp, LLM APIs) is required in automated tests; never hit live external accounts during CI runs.
