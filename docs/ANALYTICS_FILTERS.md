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
- `location` (case-insensitive substring on snapshot location)
- `employmentType` (exact enum match)
- `workMode` (exact enum match)
- `resumeId` (exact UUID match on `applications.resume_id` / `job_matches.resume_id`)
