# API Documentation — PlacementPilot AI

> [!NOTE]
> This document defines planned API modules, conventions, and service-to-service contracts. No endpoints are implemented yet.

---

## 1. API Conventions

- **Base Path**: `/api/v1` (public/client APIs served by `backend/`).
- **Internal Path**: `/internal/v1` (service-to-service APIs between `backend/`, `ai-service/`, and `job-discovery/`).
- **Data Format**: JSON (`application/json`), UTF-8, `camelCase` field names for Spring Boot APIs.
- **Timestamps**: ISO-8601 UTC (`YYYY-MM-DDTHH:mm:ssZ`).
- **Authentication**:
  - Client APIs: Bearer JWT access tokens.
  - Internal APIs: Service API key header (`X-Service-Key`) or mTLS.
- **Standard Error Envelope**:
  ```json
  {
    "timestamp": "2026-12-10T14:00:00Z",
    "status": 400,
    "error": "BAD_REQUEST",
    "message": "Human-readable error summary",
    "path": "/api/v1/applications/123/approve",
    "details": []
  }
  ```

---

## 2. Planned Backend Modules (`backend/`)

### 2.1 Auth Module (`/api/v1/auth`)
- User registration, login, token refresh, and logout.

### 2.2 Candidate Profile & Onboarding Module (`/api/v1/profile`, `/api/v1/onboarding`) — Implemented (Task 1.5)
All endpoints require a valid Bearer JWT access token; `userId` is derived strictly from the authenticated principal (`CustomUserDetails`).

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/api/v1/profile` | Retrieve aggregated candidate profile, education, experience, projects, skills, resumes, preferences, and completion summary |
| `PUT` | `/api/v1/profile` | Partial-safe update of personal/academic profile fields (`null` fields preserve existing values) |
| `GET` | `/api/v1/profile/education` | List candidate education records |
| `POST` | `/api/v1/profile/education` | Add an education record |
| `PUT` | `/api/v1/profile/education/{id}` | Update an owned education record |
| `DELETE` | `/api/v1/profile/education/{id}` | Delete an owned education record |
| `GET` | `/api/v1/profile/experience` | List candidate work/internship experience records |
| `POST` | `/api/v1/profile/experience` | Add a work experience record |
| `PUT` | `/api/v1/profile/experience/{id}` | Update an owned work experience record |
| `DELETE` | `/api/v1/profile/experience/{id}` | Delete an owned work experience record |
| `GET` | `/api/v1/profile/projects` | List candidate portfolio projects |
| `POST` | `/api/v1/profile/projects` | Add a project record |
| `PUT` | `/api/v1/profile/projects/{id}` | Update an owned project record |
| `DELETE` | `/api/v1/profile/projects/{id}` | Delete an owned project record |
| `GET` | `/api/v1/profile/skills` | List candidate skills |
| `POST` | `/api/v1/profile/skills` | Associate a skill (normalized deduplication) |
| `PUT` | `/api/v1/profile/skills/{id}` | Update an owned skill association |
| `DELETE` | `/api/v1/profile/skills/{id}` | Remove an owned skill association |
| `POST` | `/api/v1/profile/resume` | Upload a resume (`multipart/form-data`, `file` + optional `primary`; PDF/DOC/DOCX validated by magic bytes) |
| `GET` | `/api/v1/profile/resume` | List candidate resume metadata (internal `storageKey` omitted) |
| `GET` | `/api/v1/profile/resume/{id}/download` | Download an owned resume binary |
| `DELETE` | `/api/v1/profile/resume/{id}` | Delete an owned resume and its stored file |
| `GET` | `/api/v1/profile/preferences` | Retrieve job preferences, target roles, and target locations |
| `PUT` | `/api/v1/profile/preferences` | Update job preferences, target roles, and target locations transactionally |
| `GET` | `/api/v1/onboarding/status` | Get backend-calculated completion percentage, completed/pending sections, and missing required fields |
| `PUT` | `/api/v1/onboarding/complete` | Validate all required sections and mark onboarding complete |

Example `PUT /api/v1/profile` request:
```json
{
  "fullName": "Aarav Sharma",
  "phoneNumber": "+919876543210",
  "collegeName": "NIT Trichy",
  "degree": "B.Tech",
  "branch": "CSE",
  "graduationYear": 2026,
  "academicScore": 8.80,
  "academicScoreType": "CGPA_10",
  "currentCity": "Bengaluru",
  "currentState": "Karnataka",
  "currentCountry": "India"
}
```

Example `GET /api/v1/onboarding/status` response:
```json
{
  "onboardingCompleted": true,
  "onboardingCompletedAt": "2026-12-10T18:00:00Z",
  "profileCompletionPercentage": 100,
  "completedSections": ["PERSONAL_INFO", "EDUCATION", "SKILLS", "JOB_PREFERENCES", "RESUME"],
  "pendingSections": [],
  "missingRequiredFields": []
}
```

### 2.3 Admin Discovery, Company Registry & Job Sources (`/api/v1/admin/*`) — Implemented (Task 1.6)
All endpoints require `ROLE_ADMIN` (`401` if unauthenticated, `403` for `ROLE_USER`).

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/api/v1/admin/companies` | Paginated & filterable company registry (`search`, `active`, `verificationStatus`, `industry`) |
| `GET` | `/api/v1/admin/companies/{id}` | Get registered company details |
| `POST` | `/api/v1/admin/companies` | Register a company (`manualOverride=true`) |
| `PUT` | `/api/v1/admin/companies/{id}` | Update a company (`manualOverride=true`) |
| `PATCH` | `/api/v1/admin/companies/{id}/status` | Soft activate/deactivate a company |
| `POST` | `/api/v1/admin/companies/import/preview` | Dry-run preview of 16-column seed CSV |
| `POST` | `/api/v1/admin/companies/import` | Execute idempotent 16-column seed CSV import |
| `GET` | `/api/v1/admin/companies/{id}/sources` | List career sources for a company |
| `POST` | `/api/v1/admin/companies/{id}/sources` | Add a career source to a company |
| `PUT` | `/api/v1/admin/company-sources/{sourceId}` | Update a company source |
| `PATCH` | `/api/v1/admin/company-sources/{sourceId}/status` | Enable/disable a company source |
| `POST` | `/api/v1/admin/company-sources/{sourceId}/verify` | Safely verify source URL (SSRF-protected) & update health |
| `POST` | `/api/v1/admin/companies/{id}/detect-ats` | Run modular ATS detection on company careers URL |
| `GET` | `/api/v1/admin/companies/{id}/ats-detection` | Retrieve ATS detection results and evidence |
| `GET` | `/api/v1/admin/job-sources` | List job discovery sources (paginated) |
| `GET` | `/api/v1/admin/job-sources/{id}` | Get job source details |
| `POST` | `/api/v1/admin/job-sources` | Register a job source |
| `PATCH` | `/api/v1/admin/job-sources/{id}/status` | Enable/disable a job source |
| `GET` | `/api/v1/admin/job-sources/health` | Inspect operational health of all job sources |
| `GET` | `/api/v1/admin/discovery/overview` | Aggregated company coverage and source health metrics |

### 2.4 Companies & Jobs Public/Candidate Module (`/api/v1/companies`, `/api/v1/jobs`) — Planned
- Browse tracked companies and discovered job postings with role/location/status filters.

### 2.4 Matching Module (`/api/v1/matches`)
- Retrieve personalized job matches sorted by `matchScore`, view skill gaps and AI rationale.

### 2.5 Applications & Approval Module (`/api/v1/applications`)
- List pending approvals, explicitly **approve** or **skip** an application, and update post-submission status.

### 2.6 Notifications Module (`/api/v1/notifications`)
- Manage Gmail and WhatsApp preferences and inspect notification history.

### 2.7 Internal Ingestion Module (`/internal/v1/jobs/ingest`)
- Receives normalized job batches from `job-discovery/` with idempotent upsert semantics.

---

## 3. Planned AI Service Endpoints (`ai-service/`)

- `GET /health` — Service liveness/readiness check.
- `POST /internal/v1/resume/parse` — Extract structured skills and experience from resume text/PDF.
- `POST /internal/v1/match/score` — Compute match score, matched/missing skills, and rationale for a candidate-job pair (or batch).
- `POST /internal/v1/application/draft` — Generate optional tailored resume bullet suggestions or cover note for user review.

---

## Job Collection & Discovery Endpoints (Task 1.7)

### Admin Collection Operations (`ROLE_ADMIN`)
- `POST /api/v1/admin/discovery/sources/{sourceId}/collect` — Enqueue async manual collection run (`202 Accepted`, returns `CollectionRunResponse`).
- `POST /api/v1/admin/discovery/collect-all` — Enqueue async manual collection runs for all eligible active sources (`202 Accepted`).
- `GET /api/v1/admin/discovery/runs` — Paginated collection run history (`sourceId`, `status` filters).
- `GET /api/v1/admin/discovery/runs/{runId}` — Detailed collection run status and counters.
- `GET /api/v1/admin/discovery/sources/{sourceId}/status` — Source health, running flag, and latest run summary.

### Admin Job Inspection & Lifecycle (`ROLE_ADMIN`)
- `GET /api/v1/admin/jobs` — Paginated canonical job search & filter (`q`, `companyId`, `location`, `employmentType`, `workMode`, `status`, `postedAfter`).
- `GET /api/v1/admin/jobs/{jobId}` — Full canonical job details.
- `GET /api/v1/admin/jobs/{jobId}/observations` — Provenance `job_source_records` linked to the job.
- `GET /api/v1/admin/jobs/duplicates` — Paginated observations flagged `POSSIBLE_DUPLICATE` or `MANUAL_REVIEW_REQUIRED`.
- `POST /api/v1/admin/jobs/{jobId}/recheck` — Re-evaluate 72-hour expiration eligibility for one job.
- `POST /api/v1/admin/jobs/expire-stale` — Execute controlled 72-hour stale-job expiration sweep.

### Authenticated User Job Discovery (`ROLE_USER` / `ROLE_ADMIN`)
- `GET /api/v1/jobs` — Paginated active canonical jobs (`q`, `companyId`, `location`, `employmentType`, `workMode`, `postedAfter`). Excludes expired/closed jobs, raw payloads, and admin metadata.
- `GET /api/v1/jobs/{jobId}` — Active canonical job detail (`404` if expired/closed).
- `GET /api/v1/jobs/filters` — Available filter enum values.
