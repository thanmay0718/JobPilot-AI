# Application Analytics

`ApplicationStatisticsService` powers `GET /api/v1/applications/statistics` using strictly user-scoped aggregate queries with safe divide-by-zero handling.

## Returned Metrics

| Field | Definition |
|---|---|
| `totalSavedJobs` | Count of `saved_jobs` owned by the authenticated user |
| `totalSubmitted` | Applications with `applied_at IS NOT NULL` |
| `underReview` / `shortlisted` | Current count in `UNDER_REVIEW` / `SHORTLISTED` |
| `assessmentsPending` | `SCHEDULED` / `RESCHEDULED` assessment rounds (`ONLINE_ASSESSMENT`, `CODING_ASSESSMENT`, `APTITUDE_ASSESSMENT`) |
| `interviewsScheduled` / `interviewsCompleted` | Counts across `application_interview_rounds` |
| `upcomingInterviews` | Future `SCHEDULED` / `RESCHEDULED` rounds |
| `upcomingFollowUps` | Non-terminal applications with `follow_up_date >= today` (user timezone) |
| `offersReceived` | Distinct submitted applications that reached `OFFER`, `OFFER_ACCEPTED`, or `OFFER_DECLINED` |
| `offersAccepted` / `offersDeclined` | Current count in `OFFER_ACCEPTED` / `OFFER_DECLINED` |
| `rejections` / `withdrawals` | Current count in `REJECTED` / `WITHDRAWN` |
| `submittedToday` / `submittedThisWeek` / `submittedThisMonth` | Computed using the user's notification preference IANA timezone (default `Asia/Kolkata`) |
| `averageMatchScore` | Average `snapshot_match_score` for submitted applications (`null` if none) |
| `applicationToShortlistRate` | Distinct **submitted** applications explicitly reaching `SHORTLISTED` / `totalSubmitted` × 100 |
| `applicationToInterviewRate` | Distinct **submitted** applications explicitly reaching `INTERVIEW` / `totalSubmitted` × 100 |
| `applicationToOfferRate` | Distinct **submitted** applications explicitly reaching `OFFER` / `totalSubmitted` × 100 |
| `offerAcceptanceRate` | `offersAccepted` / (`offersAccepted` + `offersDeclined`) × 100 (undecided offers excluded) |

## Design Notes

- Conversion rates query `application_events` (`countDistinctSubmittedApplicationsEverReached`) with `applied_at IS NOT NULL`, so later rejections preserve earlier milestones **without** inferring skipped stages (e.g., a direct offer without an interview does not count toward `applicationToInterviewRate`).
- `totalSubmitted` is consistently defined as `applied_at IS NOT NULL` across all numerators and denominators.
- Empty datasets return `0.00` for all rates without throwing arithmetic exceptions.
- Task 1.17.9 fixed `upcomingInterviews` to use a lightweight `COUNT` query instead of loading full entity rows, and added the full Career Analytics suite under `/api/v1/analytics/*` (see [CAREER_ANALYTICS.md](CAREER_ANALYTICS.md) and [ANALYTICS_METRICS.md](ANALYTICS_METRICS.md)).
