# System Architecture — PlacementPilot AI

## 1. Architectural Overview

PlacementPilot AI follows a modular, service-oriented architecture with clear responsibility boundaries. The system separates user-facing orchestration, AI-driven matching, and high-volume job discovery into independent components backed by a shared PostgreSQL source of truth (accessed exclusively through the Spring Boot backend).

```text
+-------------------+       HTTPS / REST       +-----------------------------+
|  React Frontend   | <----------------------> |   Spring Boot Backend       |
|  (frontend/)      |                          |   (Java 21, backend/)       |
+-------------------+                          +--------------+--------------+
                                                              |
                          +-----------------------------------+-----------------------------------+
                          |                                   |                                   |
                          v                                   v                                   v
           +--------------+--------------+     +--------------+--------------+     +--------------+--------------+
           |       PostgreSQL DB         |     |    Python FastAPI AI        |     |   Notification Adapters     |
           |   (System of Record)        |     |    Service (ai-service/)    |     |   (Gmail & WhatsApp)        |
           +-----------------------------+     +-----------------------------+     +-----------------------------+
                                                              ^
                                                              | Internal REST / Webhook
                                               +--------------+--------------+
                                               |   Job Discovery Engine      |
                                               |   (job-discovery/)          |
                                               +-----------------------------+
```

---

## 2. Component Responsibilities

### 2.1 Frontend (`frontend/`)
- **Stack**: React (TypeScript, Vite/modern bundler).
- **Responsibilities**:
  - Candidate onboarding, profile & resume management.
  - Job match feed with scores, skill-gap breakdowns, and filters.
  - Approval queue where users explicitly approve or reject applications.
  - Notification preferences (Gmail / WhatsApp toggles, thresholds).

### 2.2 Backend Core (`backend/`)
- **Stack**: Java 21, Spring Boot.
- **Responsibilities**:
  - Authentication, authorization, and user/profile management.
  - Sole owner of the **PostgreSQL** database schema and migrations.
  - Orchestration of job ingestion from `job-discovery/`.
  - Requesting match scores and tailoring from `ai-service/`.
  - Managing the human-in-the-loop approval state machine.
  - Dispatching notifications via Gmail and WhatsApp integrations.

### 2.3 Database (`PostgreSQL`)
- **Responsibilities**:
  - Persistent storage for users, candidate profiles, companies (500+ target list), normalized job postings, match results, approval decisions, and notification logs.
  - Accessed only by `backend/` to maintain data integrity and single-source-of-truth invariants.

### 2.4 AI Service (`ai-service/`)
- **Stack**: Python, FastAPI.
- **Responsibilities**:
  - Stateless/ephemeral AI computation exposed over internal REST endpoints.
  - Resume parsing & structured skill extraction.
  - Semantic + rule-based job-to-candidate matching and scoring.
  - Match explanation generation and tailored application draft suggestions.

### 2.5 Job Discovery Engine (`job-discovery/`)
- **Stack**: Python (independent scheduler/worker).
- **Responsibilities**:
  - Periodic discovery of job openings across the 500 target Indian companies.
  - ATS-specific and career-page extractors.
  - Normalization, deduplication, and pushing discovered jobs to `backend/` via an authenticated internal ingestion API.

---

## 3. Integration Boundaries

1. **Frontend <-> Backend**: Public REST API over HTTPS with JWT/session authentication. Frontend never talks directly to `ai-service/`, `job-discovery/`, or PostgreSQL.
2. **Backend <-> AI Service**: Synchronous or async internal HTTP/JSON calls. `ai-service/` does not access PostgreSQL directly; `backend/` passes the required job and profile payloads.
3. **Job Discovery <-> Backend**: `job-discovery/` pushes normalized job batches to `backend/` internal ingestion endpoints authenticated via service API keys/mTLS.
4. **Backend <-> External Notification Providers**: Isolated adapter layer for Gmail API and WhatsApp Business/Cloud API with retry and rate-limit handling.

---

## 4. High-Level Data Flow

1. **Discovery**: `job-discovery/` crawls target company career pages/ATS feeds -> normalizes postings -> sends batch to `backend/`.
2. **Persistence**: `backend/` deduplicates and stores new jobs in PostgreSQL.
3. **Matching**: `backend/` sends candidate profile + new jobs to `ai-service/` -> receives match scores and skill-gap analysis -> persists `JobMatch` records.
4. **Notification**: For matches exceeding user thresholds, `backend/` dispatches alerts via **Gmail** and/or **WhatsApp** and logs delivery.
5. **Approval & Action**: User reviews the match in `frontend/` and explicitly clicks **Approve** -> `backend/` transitions the application state to `APPROVED` and records an audit event.
