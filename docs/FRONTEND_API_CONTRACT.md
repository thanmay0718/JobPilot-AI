# Frontend API Contract — PlacementPilot AI (JobPilot AI)

Reference contract for the upcoming React frontend (`Task 1.17.1`). Every endpoint below reflects the **actual implemented Spring Boot backend** (`21` controllers). No speculative endpoints are listed.

## 1. Global Conventions

- **Base URL:** `http://localhost:8080` (dev)
- **Auth:** Stateless JWT Bearer (`Authorization: Bearer <accessToken>`). Refresh token rotation via `POST /api/v1/auth/refresh`.
- **CORS:** Not currently configured in `SecurityConfig.java`. For React local development, use a Vite dev proxy or add an explicit origin allowlist (`app.cors.allowed-origins`) in `Task 1.17.1` — **never** enable wildcard `*` CORS with credentials.
- **Error Envelope (`ApiErrorResponse`):**
  ```json
  {
    "timestamp": "2026-12-27T16:10:00Z",
    "status": 400,
    "error": "BAD_REQUEST",
    "message": "Validation failed.",
    "path": "/api/v1/applications",
    "details": ["field: message"]
  }
  ```
- **Standard Status Codes:** `200 OK`, `201 Created`, `204 No Content`, `400 Bad Request`, `401 Unauthorized`, `403 Forbidden`, `404 Not Found` (also returned for cross-user access), `409 Conflict`, `500 Internal Server Error`.
- **Pagination:** Spring Data `Page<T>` (`content`, `totalElements`, `totalPages`, `number`, `size`, `first`, `last`, `empty`).
- **Dates & Times:** ISO-8601 UTC instants (`Instant`), `LocalDate` (`YYYY-MM-DD`). Default user timezone: `Asia/Kolkata`.
- **Enums:** Serialized as uppercase strings (`SUBMITTED`, `HYBRID`, `FULL_TIME`, etc.).

---

## 2. Authentication (`/api/v1/auth`)
| Method | Path | Auth | Purpose |
|---|---|---|---|
| `POST` | `/api/v1/auth/register` | Public | Register candidate account (`201 Created`, returns `AuthResponse`) |
| `POST` | `/api/v1/auth/login` | Public | Authenticate with email/password (`200 OK`, returns `AuthResponse`) |
| `POST` | `/api/v1/auth/refresh` | Public | Rotate refresh token (`200 OK`, returns new token pair) |
| `POST` | `/api/v1/auth/logout` | Public | Revoke submitted refresh token (`204 No Content`) |
| `POST` | `/api/v1/auth/logout-all` | Bearer | Revoke all active refresh tokens (`204 No Content`) |
| `GET` | `/api/v1/auth/me` | Bearer | Current user summary and roles |
| `POST` | `/api/v1/auth/email-verification/request` | Bearer | Issue single-use expiring verification token (SHA-256 digest only, 60s cooldown, masked email) |
| `POST` | `/api/v1/auth/email-verification/confirm` | Public | Explicitly confirm email ownership using raw token (`POST` only) |

## 3. Profile, Education, Experience, Projects, Skills & Preferences
- `/api/v1/profile` (`GET`, `PUT`), `/api/v1/onboarding/status` (`GET`), `/api/v1/onboarding/complete` (`PUT` — validates required profile sections and marks onboarding complete)
- `/api/v1/profile/education` (`GET`, `POST`, `PUT /{id}`, `DELETE /{id}`)
- `/api/v1/profile/experience` (`GET`, `POST`, `PUT /{id}`, `DELETE /{id}`)
- `/api/v1/profile/projects` (`GET`, `POST`, `PUT /{id}`, `DELETE /{id}`)
- `/api/v1/profile/skills` (`GET`, `POST`, `DELETE /{id}`)
- `/api/v1/profile/preferences` (`GET`, `PUT`)
- `/api/v1/profile/resume` (`GET`, `POST` multipart upload, `PATCH /{id}/rename`, `POST /{collectionId}/versions` multipart, `GET /{id}/versions`, `PUT /{id}/primary`, `GET /{id}/download`, `DELETE /{id}`, `POST /{id}/parse`, `GET /{id}/parsed`)

## 4. Job Discovery (`/api/v1/jobs`, Bearer)
| Method | Path | Query Params | Purpose |
|---|---|---|---|
| `GET` | `/api/v1/jobs` | `q`, `companyId`, `companyIds`, `location`, `locations`, `roleCategories`, `employmentType`, `workMode`, `postedAfter`, `fresherOnly`, `page`, `size`, `sort` | Search/filter active canonical jobs |
| `GET` | `/api/v1/jobs/eligible` | `companyIds`, `postedAfter`, `page`, `size`, `sort` | Personalized jobs matching saved preferences (`CONFIRMED` / `PARTIAL_UNKNOWN`) |
| `GET` | `/api/v1/jobs/{jobId}` | — | Active canonical job detail |
| `GET` | `/api/v1/jobs/filters` | — | Filter dropdown options |

## 5. Matching (`/api/v1/matches`, Bearer)
| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/matches/readiness` | Authoritative readiness state & counts (strict primary resume, no fallback) |
| `POST` | `/api/v1/matches/find-mine` | Bounded single-candidate matching pass using parsed primary resume (`409` on concurrent duplicate) |
| `POST` | `/api/v1/matches/jobs/{jobId}` | Compute/persist versioned match snapshot (optional `{ "resumeId": "..." }`) |
| `POST` | `/api/v1/matches/jobs/{jobId}/analyze` | Side-effect-free job-specific resume analysis for an exact `resumeId` (no DB writes, no notifications, no primary mutation) |
| `GET` | `/api/v1/matches` | Paginated latest matches (`q`, `location`, `workMode`, `employmentType`, `confidenceLevel`, `minScore`, `qualifiedOnly`, `belowThresholdOnly`, `savedOnly`, `postedAfter`, `sortBy` [`score_desc`/`posted_desc`/`matched_desc`/`company_asc`], `page`, `size`) |
| `GET` | `/api/v1/matches/{matchId}` | Specific owned match snapshot & explanation |
| `GET` | `/api/v1/matches/jobs/{jobId}` | Latest match snapshot for a job |
| `GET` | `/api/v1/matches/jobs/{jobId}/history` | Match history for a job |

## 6. Saved Jobs (`/api/v1/saved-jobs`, Bearer)
| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/saved-jobs` | Idempotent bookmark (`{ "jobId": "...", "notes": "..." }`) |
| `GET` | `/api/v1/saved-jobs` | Paginated bookmarks with server-side `q`, `status` (`ACTIVE`/`EXPIRED`), `applied` (`true`/`false`), `sortBy` (`saved_desc`/`company_asc`/`title_asc`), `page`, `size` (≤ 100) and `alreadyApplied` flag |
| `GET` | `/api/v1/saved-jobs/status` | Bounded bulk lookup (`jobIds` query param, max 100 UUIDs) returning saved job IDs owned by the authenticated candidate |
| `DELETE` | `/api/v1/saved-jobs/{jobId}` | Remove bookmark (preserves canonical job & application history) |

## 7. Application Tracking (`/api/v1/applications`, Bearer)
| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/applications` | Create tracked application (never submits externally) |
| `GET` | `/api/v1/applications` | Search/filter/sort (`q` [OR across company/title/ref], `status`, `company`, `jobTitle`, `location`, `appliedFrom`, `appliedTo`, `minMatchScore`, `maxMatchScore`, `resumeId`, `employmentType`, `workMode`, `hasUpcomingInterviews`, `hasPendingFollowUp`, `page`, `size` ≤ 100, `sort` whitelist: `appliedAt`, `updatedAt`, `company`, `snapshotCompanyName`, `matchScore`, `snapshotMatchScore`, `jobTitle`, `snapshotJobTitle`) |
| `GET` | `/api/v1/applications/statistics` | User-scoped funnel & conversion analytics (incl. `upcomingFollowUps`) |
| `GET` | `/api/v1/applications/upcoming-interviews` | Upcoming scheduled/rescheduled rounds |
| `GET` | `/api/v1/applications/interviews` | All owned interview and assessment rounds |
| `GET` | `/api/v1/applications/recruiters` | All owned recruiter contacts |
| `GET` | `/api/v1/applications/offers` | All owned employment/internship offers |
| `GET` | `/api/v1/applications/{id}` | Single owned application with historical snapshot |
| `PATCH` | `/api/v1/applications/{id}` | Update metadata/notes/follow-up (blocks `resumeId` change after submission) |
| `POST` | `/api/v1/applications/{id}/approve` | Record explicit user approval |
| `POST` | `/api/v1/applications/{id}/skip` | Mark skipped |
| `POST` | `/api/v1/applications/{id}/mark-applied` | Record explicit external submission & re-snapshot match for selected resume |
| `PATCH` | `/api/v1/applications/{id}/status` | Validated status transition (or audited `correction: true` with comment) |
| `GET` | `/api/v1/applications/{id}/history` | Immutable chronological event timeline |
| `POST` / `GET` | `/api/v1/applications/{id}/interviews` | Create / list interview & assessment rounds |
| `PATCH` | `/api/v1/applications/{id}/interviews/{roundId}` | Update round status, schedule, feedback, result |
| `PUT` / `GET` | `/api/v1/applications/{id}/recruiter` | Upsert / retrieve recruiter contact |
| `PUT` / `GET` | `/api/v1/applications/{id}/offer` | Upsert / retrieve offer (auto-transitions `OFFER` → `OFFER_ACCEPTED`/`OFFER_DECLINED`) |

## 8. Notifications (`/api/v1/notifications`, Bearer)
| Method | Path | Purpose |
|---|---|---|
| `GET` / `PUT` | `/api/v1/notifications/preferences` | Get / update channel, threshold, timezone, quiet-hours preferences |
| `GET` | `/api/v1/notifications` | Paginated visible in-app alerts (`unreadOnly`, `category` [`ALL`/`BEST_MATCHES`/`CAREER_UPDATES`/`ACCOUNT_SECURITY`], `q`) |
| `GET` | `/api/v1/notifications/summary` | Real user-scoped briefing counts, top spotlight, automation health, and server-level Gmail delivery flags |
| `GET` | `/api/v1/notifications/reconcile/preview` | Dry-run preview of existing qualified recommendations missing in-app notifications |
| `POST` | `/api/v1/notifications/reconcile` | Idempotent in-app-only recovery for missing qualified recommendation notifications (never sends Gmail) |
| `GET` | `/api/v1/notifications/unread-count` | Unread alert count |
| `GET` | `/api/v1/notifications/{notificationId}` | Single owned in-app alert |
| `PATCH` | `/api/v1/notifications/{notificationId}/read` | Mark alert read (idempotent) |
| `PATCH` | `/api/v1/notifications/read-all` | Mark all alerts read (idempotent) |

## 9. Career Analytics (`/api/v1/analytics`, Bearer)
Read-only, strictly user-scoped Career Analytics endpoints added in **Task 1.17.9**:
- `GET /api/v1/analytics/overview` — KPIs, deltas, sparklines, milestones, top insights, filter options
- `GET /api/v1/analytics/applications` — Timeline (`DAILY`/`WEEKLY`/`MONTHLY`), milestones, status distribution, outcomes, 26-week calendar
- `GET /api/v1/analytics/interviews` — Round counts, 9-enum breakdown, median stage timings, recent feedback
- `GET /api/v1/analytics/resumes` — Historical resume version performance with deleted retention & sample-size warnings
- `GET /api/v1/analytics/skills` — Deduplicated skill demand, coverage, missing required/preferred gaps, priority scores
- `GET /api/v1/analytics/companies` — Personal company application history with search, sorting, pagination, and drill-down
- `GET /api/v1/analytics/insights` — Deterministic personalized career insights

Shared query parameters: `range` (`7d`, `30d`, `90d`, `6m`, `this_year`, `all_time`, `custom`), `from`, `to`, `company`, `role`, `location`, `employmentType`, `workMode`, `resumeId`.

## 10. Company Intelligence (`/api/v1/companies`, Bearer)
Candidate-safe, read-only Company Intelligence endpoints added in **Task 1.17.10** (`active = true AND verificationStatus = VERIFIED` only):
- `GET /api/v1/companies` — `q`, `industry`, `sizeCategory`, `location`, `role`, `workMode`, `employmentType`, `fresherOnly`, `hasOpenings`, `hasQualifiedMatches`, `previouslyApplied`, `hasSavedJobs`, `minMatchScore`, `sortBy`, `page`, `size` (≤ 100)
- `GET /api/v1/companies/filters` — industries, size categories, HQ locations, employment types, work modes
- `GET /api/v1/companies/{companyId}` — candidate-safe company profile & summary
- `GET /api/v1/companies/{companyId}/insights` — company-specific skill demand & match intelligence (non-stale active matches)
- `GET /api/v1/companies/{companyId}/history` — authenticated candidate's personal application history for this company

## 11. Dashboard, Health & Admin
- Authenticated dashboard aggregate: `GET /api/v1/dashboard/summary` (returns `eligibleOpportunities`, `qualifiedMatches`, `unreadNotifications`, `applicationStats`, `onboardingStatus`)
- Public health: `GET /api/v1/health`, `GET /actuator/health`
- Admin (`ROLE_ADMIN` required): `/api/v1/admin/companies`, `/api/v1/admin/company-sources`, `/api/v1/admin/job-sources`, `/api/v1/admin/jobs`, `/api/v1/admin/discovery/**`

## 10. Known Frontend Integration Gaps (Not Yet Built)
1. **CORS allowlist** is not yet configured in `SecurityConfig.java` (use Vite dev proxy or explicit origin allowlist in Task 1.17.1).
2. **Public candidate company list/detail endpoint** (`/api/v1/companies`) does not exist yet (companies are currently returned embedded in job payloads and admin APIs).
3. **OpenAPI / Swagger UI** is available at `/swagger-ui.html` and `/v3/api-docs` for live TypeScript type generation.
