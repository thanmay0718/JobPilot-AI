# Analytics Filters & Timezone Semantics — JobPilot AI

## Supported Ranges
- `7d`: Last 7 local days (inclusive of today)
- `30d` (default): Last 30 local days
- `90d`: Last 90 local days
- `6m`: Last 6 calendar months
- `this_year`: Jan 1 of current year through today
- `all_time`: No start bound (`comparisonAvailable = false`)
- `custom`: Inclusive `from` and `to` (`YYYY-MM-DD`, max 1,826 days, `from <= to`)

## Timezone & DST Handling
- Uses the candidate's saved IANA timezone from `NotificationPreference.timezone`, falling back to `Asia/Kolkata`.
- Inclusive local dates `[fromDate, toDate]` convert to half-open UTC intervals `[fromDate.atStartOfDay(zone), toDate.plusDays(1).atStartOfDay(zone))`, handling spring-forward and fall-back DST transitions accurately.
- Equivalent previous periods match exact day length immediately preceding `fromDate`.

## Additional Filters
- `company` (case-insensitive substring)
- `role` (case-insensitive substring on job title)
- `location` (alias-aware via `LocationNormalizer.aliasesLower(...)`, matching `Bengaluru`/`Bangalore`/`BLR`, `Gurugram`/`Gurgaon`, `Visakhapatnam`/`Vizag`, `Mumbai`/`Bombay`, `Chennai`/`Madras`, `Kolkata`/`Calcutta`, etc. against both `applications.snapshot_location` and `job_locations` in bounded batches)
- `employmentType` (exact enum match)
- `workMode` (exact enum match)
- `resumeId` (exact UUID match on `applications.resume_id` / `job_matches.resume_id`)

## Date Source Per Metric
- Application submissions & resume performance: `applications.applied_at`
- Application milestones: `application_events.to_status` scoped to submitted applications
- Historical interview counts (`totalRounds`, `completedRounds`, `cancelledRounds`, `byRoundType`, `recentFeedback`): `application_interview_rounds.scheduled_at` (fallback `created_at`) strictly inside `[periodStart, periodEndExclusive)`
- Current upcoming interviews, pending assessments, and past awaiting update: current active schedule state across matching applications (never inflated into historical period totals)
- Current skill intelligence: `job_matches.generated_at` filtered to `latest = true AND stale = false AND job.status = ACTIVE`

## Frontend Debouncing & Reset
- Text filters (`company`, `role`, `location`, `companySearch`) are debounced by `300ms`.
- Company pagination automatically resets to page `0` whenever any global filter changes.
