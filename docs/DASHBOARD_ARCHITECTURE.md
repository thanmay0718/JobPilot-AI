# Dashboard Architecture — JobPilot AI

Implemented in `Task 1.17.3` at `/overview` ([DashboardPage.tsx](file:///c:/Users/bunny/JobPilot-AI/frontend/src/features/dashboard/DashboardPage.tsx)).

## Data Sources
| Widget | Backend Endpoint | Notes |
|---|---|---|
| Summary KPIs | `GET /api/v1/dashboard/summary` | Aggregated server-side counts (`eligibleOpportunities`, `qualifiedMatches`, `unreadNotifications`, `applicationStats`, `onboardingStatus`) |
| Top Match Spotlight | `GET /api/v1/matches?size=6` | Filters to non-stale, `latest=true`, prefers `QUALIFIED` |
| Recent Applications | `GET /api/v1/applications?size=5&sort=updatedAt,desc` | Preserves historical `snapshot_*` fields |
| Upcoming Interviews | `GET /api/v1/applications/upcoming-interviews` | Formatted in the round's saved IANA timezone |
| Profile & Resume Readiness | `GET /api/v1/profile` | Server-verified completeness %, active resume filename & parse status, saved skill count |

## Resilience & Session Safety
- Independent loading, empty, and error/retry states per widget so one failed request never breaks the dashboard.
- Strictly zero synthetic statistics, fake trends, or hardcoded names in production builds.
- Single-flight token refresh scoped by `generationRef` prevents a `401` retry from a previous user session from executing under a newly logged-in user.
