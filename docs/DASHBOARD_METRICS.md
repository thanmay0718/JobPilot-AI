# Dashboard Metrics — JobPilot AI

All metrics displayed on `/overview` come from strictly user-scoped server aggregates (`GET /api/v1/dashboard/summary`):

- **Eligible Opportunities:** Count of active canonical jobs matching the candidate's saved job preferences (`JobQueryService.findEligibleJobIds`).
- **Qualified Matches:** Count of current (`latest = true`, `stale = false`) matches with `qualificationStatus = QUALIFIED`.
- **Applications Submitted:** Applications where `appliedAt IS NOT NULL` (consistent with `ApplicationStatisticsService`).
- **Upcoming Interviews:** Count of future `SCHEDULED` / `RESCHEDULED` rounds across owned applications.
- **Offer Acceptance Rate:** `offersAccepted / (offersAccepted + offersDeclined) × 100` (undecided offers excluded).
- **Profile Completeness:** Server-computed percentage from `ProfileCompletionService` (not an ATS or hiring-probability score).
- **Unread Notifications:** Count of `inAppVisible = true` unread job alerts (excludes email-only login security notifications).
