# Development Roadmap — PlacementPilot AI

This roadmap outlines the phased delivery of PlacementPilot AI from initial repository foundation to production readiness.

---

## Phase 0: Project Foundation
- Repository initialization, folder structure, and universal agent governance (`AGENTS.md`).
- Core requirements, architecture, database, API, and testing documentation.
- Local development standards (`.gitignore`, `.editorconfig`, [DEVELOPMENT_ENVIRONMENT.md](DEVELOPMENT_ENVIRONMENT.md), and initial company seed specification).

## Phase 1: Backend Foundation
- Initialize Java 21 + Spring Boot project skeleton in `backend/`.
- Configure PostgreSQL connection, database migration tooling (Flyway/Liquibase), and health/actuator endpoints.
- Establish standard error handling, logging, and base API conventions.

## Phase 2: Authentication and User Profiles
- Implement user registration, login, JWT authentication, and security filters.
- Implement candidate profile, skills, preferred locations, target roles, and resume metadata management.

## Phase 3: Company Discovery Engine
- Build the company registry and discovery pipeline in `job-discovery/` targeting the initial 500 Indian companies.
- Store and manage company metadata, career page URLs, and crawl schedules.

## Phase 4: ATS Detection Engine
- Implement automated detection of Applicant Tracking Systems (e.g., Greenhouse, Lever, Workday, Ashby, custom career portals).
- Map detected ATS platforms to structured extraction adapters.

## Phase 5: Job Collection Engine
- Implement scheduled and resilient job fetching across detected ATS platforms and company career pages.
- Handle rate limiting, retries, and raw job payload capture.

## Phase 6: Job Normalization and Deduplication
- Normalize collected job postings into a canonical schema (title, role category, location, experience, skills, apply URL).
- Implement idempotent deduplication and authenticated batch ingestion into `backend/`.

## Phase 7: AI Job Matching Engine
- Initialize Python FastAPI service in `ai-service/`.
- Implement resume parsing, skill extraction, candidate-to-job match scoring (0–100), and skill-gap rationale generation.

## Phase 8: Agent Orchestration
- Orchestrate end-to-end workflows across `backend/`, `job-discovery/`, and `ai-service/`.
- Manage matching triggers, tailored draft preparation, and human-in-the-loop approval state transitions.

## Phase 9: Notification System
- Implement Gmail and WhatsApp notification adapters in `backend/`.
- Support user preferences, match-score thresholds, digest modes, quiet hours, and delivery audit logs.

## Phase 10: React Frontend
- Initialize React application in `frontend/`.
- Build candidate profile/resume management, personalized job match feed, notification preferences, and the approval queue UI.

## Phase 11: Application Tracking
- Implement full post-approval application lifecycle tracking (`APPROVED` -> `SUBMITTED` -> `INTERVIEW` / `OFFER` / `REJECTED`).
- Provide status history, notes, and analytics views while enforcing explicit user approval before submission.

## Phase 12: Integration and Production Testing
- Execute end-to-end integration tests, Playwright UI flows, security & isolation audits, and load testing.
- Finalize production deployment configuration, observability, and operational runbooks.
