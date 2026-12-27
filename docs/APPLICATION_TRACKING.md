# Application Tracking & Career Management

Task 1.16 extends the existing `applications` and `application_events` module into a complete, human-in-the-loop career management backend.

## Core Safety Guarantees

- **Human-in-the-loop only:** Creating a tracked application (`POST /api/v1/applications`) or approving it (`POST /api/v1/applications/{id}/approve`) **never** submits an application externally.
- **Explicit submission recording:** Only `POST /api/v1/applications/{id}/mark-applied` transitions an application to `SUBMITTED` with `applied_at`.
- **Historical accuracy:** At creation **and** upon explicit submission (`mark-applied` or audited transition to `SUBMITTED`), the backend snapshots `snapshot_job_title`, `snapshot_company_name`, `snapshot_location`, `snapshot_match_score`, `snapshot_matched_skills`, `snapshot_missing_skills`, and `snapshot_resume_name` strictly for the selected `(user, job, resume)` triple. Unavailable match evidence is stored as `null` (never carried over from a different resume). Ordinary `PATCH /{id}` metadata updates cannot mutate `resume_id` after submission.
- **Strict ownership isolation:** Every endpoint scopes queries by the authenticated user ID (`@AuthenticationPrincipal CustomUserDetails`). Cross-user access returns `404 Not Found`.
- **URL & timezone validation:** External URLs (`applicationUrl`, `meetingUrl`, `profileUrl`) must use `http://` or `https://`. Interview timezones must be valid IANA timezone IDs.

## Database Schema (Flyway `V22`)

Migration: `V22__add_application_tracking_lifecycle_and_career_tables.sql`

### Extended Table: `applications`
- `resume_id` (FK to `resumes(id)` `ON DELETE SET NULL`)
- `application_source`, `reference_number`, `follow_up_date`, `rejection_reason`, `withdrawal_reason`
- Snapshot columns: `snapshot_job_title`, `snapshot_company_name`, `snapshot_location`, `snapshot_match_score`, `snapshot_matched_skills`, `snapshot_missing_skills`, `snapshot_resume_name`
- Indexes: `idx_applications_user_updated`, `idx_applications_user_applied`
- Expanded status check constraints (`chk_applications_status`, `chk_application_events_to_status`) for all 13 statuses.

### New Tables
- `saved_jobs` (`uq_saved_jobs_user_job`) — bookmarks decoupled from application submission; removing a bookmark never deletes canonical jobs or application history.
- `application_interview_rounds` — multi-round assessments and interviews with schedule, timezone, mode, meeting link, interviewer details, preparation notes, feedback, and result.
- `application_recruiters` (`uq_app_recruiters_app`) — recruiter contact details and follow-up tracking per application.
- `application_offers` (`uq_app_offers_app`) — compensation details (`NUMERIC(14,2)`), joining date, response deadline, and offer decision (`PENDING`, `ACCEPTED`, `DECLINED`). Recording `ACCEPTED` or `DECLINED` automatically transitions `OFFER` applications to `OFFER_ACCEPTED` or `OFFER_DECLINED`.

## REST API Inventory

### Saved Jobs (`/api/v1/saved-jobs`)
| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/saved-jobs` | Save/bookmark a job (idempotent) |
| `GET` | `/api/v1/saved-jobs` | Paginated saved jobs for current user |
| `DELETE` | `/api/v1/saved-jobs/{jobId}` | Remove bookmark without deleting application history |

### Applications (`/api/v1/applications`)
| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/applications` | Create tracked application with historical snapshot |
| `GET` | `/api/v1/applications` | List/filter/paginate (`status`, `company`) |
| `GET` | `/api/v1/applications/statistics` | User-scoped analytics & conversion rates |
| `GET` | `/api/v1/applications/upcoming-interviews` | Upcoming scheduled/rescheduled rounds |
| `GET` | `/api/v1/applications/{id}` | Retrieve single application |
| `PATCH` | `/api/v1/applications/{id}` | Update metadata/notes/resume ref |
| `POST` | `/api/v1/applications/{id}/approve` | Record explicit user approval |
| `POST` | `/api/v1/applications/{id}/skip` | Skip opportunity |
| `POST` | `/api/v1/applications/{id}/mark-applied` | Record explicit external submission |
| `PATCH` | `/api/v1/applications/{id}/status` | Validated status transition (or audited `correction=true`) |
| `GET` | `/api/v1/applications/{id}/history` | Immutable chronological audit timeline |
| `POST` | `/api/v1/applications/{id}/interviews` | Add interview/assessment round |
| `GET` | `/api/v1/applications/{id}/interviews` | List rounds for an application |
| `PATCH` | `/api/v1/applications/{id}/interviews/{roundId}` | Update round schedule, status, feedback, result |
| `PUT` | `/api/v1/applications/{id}/recruiter` | Upsert recruiter contact |
| `GET` | `/api/v1/applications/{id}/recruiter` | Get recruiter contact |
| `PUT` | `/api/v1/applications/{id}/offer` | Upsert offer & auto-transition decision |
| `GET` | `/api/v1/applications/{id}/offer` | Get offer record |
