# Interview Management — JobPilot AI

Implemented in `Stage B — Task 1.17.7` inside the authenticated `AppShell` under the **Interviews** navigation route (`interviews`).

## Architecture
- **Component:** `frontend/src/features/interviews/InterviewsPage.tsx`
- **Backend Endpoints Reused & Extended:**
  - `GET /api/v1/applications/interviews` (all owned interview & assessment rounds ordered by `scheduledAt`)
  - `GET /api/v1/applications/upcoming-interviews` (existing)
  - `POST /api/v1/applications/{id}/interviews` (existing)
  - `PATCH /api/v1/applications/{id}/interviews/{roundId}` (existing)
- **Sub-sections:** `Overview` (KPI strip + Next Interview Spotlight + upcoming schedule), `Calendar` (monthly grid + daily agenda + leap-year/timezone safe display), `Assessments`, `Recruiters`, and `Offers`.
- **Safety:** External meeting links validated (`http`/`https` only), never creates external calendar invites, never marks completed automatically.
