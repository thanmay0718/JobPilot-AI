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
| `POST` | `/api/v1/profile/resume/{id}/parse` | Explicitly parse an owned PDF or DOCX resume via `ai-service/` without overwriting profile tables (`200 OK` with `parseStatus=PARSED` or `FAILED` + `errorCode`/`errorSummary`; `401` if unauthenticated; `404` if not found or owned by another user) |
| `GET` | `/api/v1/profile/resume/{id}/parsed` | Retrieve structured parse results (skills, education, experience, projects, confidence, missing fields) for an owned resume (`200 OK`, `401` if unauthenticated, `404` if not found/owned/unparsed) |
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

### 2.4 Matching Module (`/api/v1/matches`) — Implemented (Task 1.10)
All endpoints require a valid Bearer JWT access token; `userId` is derived strictly from the authenticated principal (`CustomUserDetails`).

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/api/v1/matches/jobs/{jobId}` | Compute and persist a versioned match snapshot (`isLatest=true`, preserving history) for an `ACTIVE` job using the candidate's parsed resume (optional `{ "resumeId": "..." }`), profile skills, and preferences (`200 OK`; `401` if unauthenticated; `404` if job/resume missing or unowned) |
| `GET` | `/api/v1/matches` | Paginated latest matches for the authenticated candidate ordered by `matchScore DESC` (optional `minScore`, `page`, `size`) |
| `GET` | `/api/v1/matches/{matchId}` | Retrieve a specific owned match snapshot and explanation (`404` if not found or owned by another user) |
| `GET` | `/api/v1/matches/jobs/{jobId}` | Retrieve the latest match snapshot for an active job (`404` if not found) |
| `GET` | `/api/v1/matches/jobs/{jobId}/history` | Retrieve all historical match snapshots for a job owned by the authenticated candidate ordered by `generatedAt DESC` |

### 2.5 Applications & Approval Module (`/api/v1/applications`)
- List pending approvals, explicitly **approve** or **skip** an application, and update post-submission status.

### 2.6 Notifications Module (`/api/v1/notifications`)
- Manage Gmail and WhatsApp preferences and inspect notification history.

### 2.7 Internal Ingestion Module (`/internal/v1/jobs/ingest`)
- Receives normalized job batches from `job-discovery/` with idempotent upsert semantics.

---

## 3. AI Service Endpoints (`ai-service/`)

- `GET /health` — Service liveness/readiness check.
- `POST /internal/v1/resume/parse` — Implemented (Task 1.9). Authenticated via `X-Service-Key` (`multipart/form-data`: `file`, `content_type`). Validates size/magic bytes (`PDF`/`DOCX`, rejecting legacy `.doc` with `UNSUPPORTED_FORMAT_FOR_PARSING`) and extracts structured skills, education, experiences, dates/duration, projects, confidence, and missing fields in memory without database access or PII logging.
- `POST /internal/v1/match/score` — Implemented (Task 1.10). Authenticated via `X-Service-Key` (`application/json`). Deterministic algorithm `v1.0.0-deterministic`: normalizes skills, compares required/preferred job skills separately (`55%` weight: `80%` required / `20%` preferred), evaluates role (`20%`), experience (`15%`), and location/work-mode (`10%`) over **known** factors only, and returns `matchScore`, `dataCompletenessScore`, `confidenceLevel` (`HIGH`/`MEDIUM`/`LOW`), tri-state fit statuses (`MATCHED`/`PARTIAL`/`MISMATCH`/`UNKNOWN`), `unknownData`, and non-judgmental skill-gap explanations without database access or PII logging.
- `POST /internal/v1/application/draft` — Planned: Generate optional tailored resume bullet suggestions or cover note for user review.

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
- `GET /api/v1/jobs` — Paginated active canonical jobs (`q`, `companyId`, `companyIds`, `location`, `locations`, `roleCategories`, `employmentType`, `workMode`, `postedAfter`, `fresherOnly`). Normalizes equivalent city names (e.g., `Bangalore` ↔ `Bengaluru`) and excludes expired/closed jobs, raw payloads, and admin metadata.
- `GET /api/v1/jobs/eligible` — Paginated active canonical jobs filtered against the authenticated candidate's own saved `JobPreference`, `PreferredRole`s, `PreferredLocation`s, and `UserProfile` (`userId` derived strictly from JWT principal; optional `companyIds`, `postedAfter`, pagination, sorting). Returns `eligibilityStatus` (`CONFIRMED` vs `PARTIAL_UNKNOWN`), `matchedCriteria`, and `unknownCriteria`.
- `GET /api/v1/jobs/{jobId}` — Active canonical job detail (`404` if expired/closed).
- `GET /api/v1/jobs/filters` — Available filter enum values.

### Admin Job Source Provisioning (`ROLE_ADMIN`)
- `POST /api/v1/admin/job-sources/provision-verified` — Idempotently provisions collectable `JobSource` records for active, `VERIFIED` companies whose `CompanySource` is `active=true`, `verificationStatus` in `{VERIFIED, REDIRECTED}`, `atsPlatform` in `{GREENHOUSE, LEVER, ASHBY}`, and non-blank `atsTenantIdentifier`.

Example `GET /api/v1/jobs/eligible?page=0&size=20&sort=postedAt,desc` response (`200 OK`):
```json
{
  "content": [
    {
      "id": "b1c2d3e4-1111-2222-3333-444455556666",
      "companyId": "a1b2c3d4-0000-1111-2222-333344445555",
      "companyName": "Example Tech India",
      "title": "Software Engineer - Backend",
      "canonicalUrl": "https://boards.greenhouse.io/example/jobs/12345",
      "roleCategory": "SDE_SOFTWARE_ENGINEER",
      "workMode": "HYBRID",
      "employmentType": "FULL_TIME",
      "status": "ACTIVE",
      "postedAt": "2026-12-20T10:00:00Z",
      "locations": [
        {
          "city": "Bengaluru",
          "state": "Karnataka",
          "countryCode": "IN",
          "remote": false,
          "rawLocationText": "Bangalore, India"
        }
      ],
      "experienceMinYears": null,
      "experienceMaxYears": null,
      "salaryMin": null,
      "salaryMax": null,
      "salaryCurrency": "INR",
      "eligibilityStatus": "PARTIAL_UNKNOWN",
      "matchedCriteria": ["ROLE_CATEGORY", "LOCATION", "WORK_MODE"],
      "unknownCriteria": ["EXPERIENCE_UNSPECIFIED", "SALARY_UNSPECIFIED"]
    }
  ],
  "pageable": {
    "pageNumber": 0,
    "pageSize": 20,
    "sort": { "sorted": true, "unsorted": false, "empty": false }
  },
  "totalElements": 1,
  "totalPages": 1,
  "last": true,
  "first": true,
  "size": 20,
  "number": 0,
  "numberOfElements": 1,
  "empty": false
}
```

## Career Analytics Endpoints (Task 1.17.9)

All endpoints require Bearer JWT authentication and derive `userId` strictly from `CustomUserDetails`.

- `GET /api/v1/analytics/overview`
- `GET /api/v1/analytics/applications?granularity=DAILY|WEEKLY|MONTHLY`
- `GET /api/v1/analytics/interviews`
- `GET /api/v1/analytics/resumes`
- `GET /api/v1/analytics/skills`
- `GET /api/v1/analytics/companies?q=&sortBy=applications|interviews|offers|score|recent|company&sortDir=asc|desc&page=0&size=20`
- `GET /api/v1/analytics/insights`

## Side-Effect-Free Resume Analysis (Task 1.17.9.2)

- `POST /api/v1/matches/jobs/{jobId}/analyze` — body `{ "resumeId": "<uuid>" }` (optional). Calls the deterministic AI matching engine for the exact resume version without persisting `job_matches`, changing the primary resume, marking matches stale, or triggering notifications.

See [CAREER_ANALYTICS.md](CAREER_ANALYTICS.md), [ANALYTICS_METRICS.md](ANALYTICS_METRICS.md), [ANALYTICS_FILTERS.md](ANALYTICS_FILTERS.md), and [JOB_SPECIFIC_RESUME_ANALYSIS.md](JOB_SPECIFIC_RESUME_ANALYSIS.md) for response semantics, formulas, and timezone rules.
