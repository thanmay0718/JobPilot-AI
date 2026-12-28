# Frontend Application Tracker — JobPilot AI

Implemented in `Stage B — Task 1.17.6` inside the authenticated `AppShell` under the **Applications** navigation route (`applications`).

## Architecture
- **Components:** `frontend/src/features/applications/ApplicationsPage.tsx`, `frontend/src/features/applications/MarkAsAppliedModal.tsx`
- **Backend APIs Reused:** `GET /api/v1/applications` (13 filters, bounded pagination, sort whitelist), `GET /api/v1/applications/statistics`, `POST /api/v1/applications`, `PATCH /api/v1/applications/{id}`, `POST /api/v1/applications/{id}/mark-applied`, `PATCH /api/v1/applications/{id}/status`, `GET /api/v1/applications/{id}/history`, `GET /api/v1/applications/{id}/interviews`, `GET /api/v1/applications/{id}/recruiter`, `GET /api/v1/applications/{id}/offer`.

## Views & Capabilities
- **Server-Calculated KPI Strip:** Submitted, In progress, Shortlisted, Upcoming interviews, Offers received, Pending follow-ups.
- **Board View:** Accessible Kanban columns (`Preparing`, `Applied`, `Screening`, `Assessment`, `Interview`, `Offer`, `Closed`) with explicit transition controls — never drag-only. Displays `X of Y applications shown` for pagination honesty.
- **List View:** Server-side paginated/filtered/sorted table with company search, status filter, location filter, follow-up/interview filters, and sort options.
- **Explicit Submission Workflow:** `MarkAsAppliedModal` requires explicit candidate confirmation (*"Have you already submitted this application through the employer's official portal?"*) with optional resume selector, applied date, reference number, and note.
- **Historical Snapshots & Timeline:** Distinguishes historical resume/match snapshot (`Not recorded` when absent) from current profile; renders chronological activity timeline from real `application_events` rows.
