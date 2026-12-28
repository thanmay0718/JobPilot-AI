# Frontend Saved Jobs — JobPilot AI

Implemented in `Stage B — Task 1.17.6` inside the authenticated `AppShell` under the **Saved Jobs** navigation route (`saved`).

## Architecture
- **Shared State:** `frontend/src/state/SavedJobsContext.tsx` maintains in-memory saved job IDs/items with optimistic updates, duplicate-click guards (`busyRef`), rollback on API failure, and strict reset on logout or user switch.
- **Component:** `frontend/src/features/saved/SavedJobsPage.tsx`
- **Backend APIs Reused:** `GET /api/v1/saved-jobs`, `POST /api/v1/saved-jobs`, `DELETE /api/v1/saved-jobs/{jobId}`, `GET /api/v1/jobs/{jobId}`, `POST /api/v1/applications`, `POST /api/v1/applications/{id}/mark-applied`.

## Capabilities
- **Presentation Modes:** Responsive **Cards** (`TiltCard`) and compact **List** views.
- **Search, Filter & Sort:** Title/company search, status filter (`All`, `Active`, `Expired / closed`, `Applied`, `Not applied`), sort (`Recently saved`, `Company A–Z`, `Job title A–Z`).
- **Enrichment:** Preloaded latest match badges (`MatchRing`) without N+1 calls.
- **Lifecycle Safety:** Bookmarks are preserved when applying or when a posting expires; expired jobs are clearly labeled and unavailable submission actions are hidden.
