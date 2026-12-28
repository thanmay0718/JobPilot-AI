# Interview Calendar Rules — JobPilot AI

## Time-Aware Round Classifications
Implemented in `frontend/src/features/interviews/interviewScheduleUtils.ts`:
- `COMPLETED` — persisted `COMPLETED` (never upcoming)
- `CANCELLED` — persisted `CANCELLED` (never upcoming)
- `UNSCHEDULED` — active round with missing `scheduledAt` (`Time TBD`)
- `IN_PROGRESS` — active round where `durationMinutes > 0` and `now >= start && now < end`
- `STARTING_SOON` — active round starting within the next 30 minutes
- `UPCOMING` — active round starting more than 30 minutes from now
- `PAST_AWAITING_UPDATE` — active round whose start time has passed without completion/cancellation (never shown as Next Interview Spotlight)

Clocks refresh every `60s` locally without extra API requests.

## Interval-Overlap Conflict Detection
Two active (`SCHEDULED`/`RESCHEDULED`) rounds conflict iff:
`proposedStart < existingEnd AND proposedEnd > existingStart`
- Back-to-back rounds (`proposedStart === existingEnd`) do **not** conflict.
- Cancelled rounds and the current round being rescheduled are excluded.
- Rounds without a valid positive duration never receive fabricated end times.
- Overlapping schedules require explicit candidate confirmation before saving.

## Calendar Views & Timezones
- **Month**, **Week**, and **Agenda** (`Today`, `Tomorrow`, `Upcoming`, `Past · awaiting update`) views with event-type filters.
- `formatDateKeyInTimezone`, `isoToDateTimeLocalInput`, and `zonedDateTimeInputToUtcIso` prevent UTC off-by-one-day shifts across `Asia/Kolkata`, `UTC`, `America/New_York`, `Europe/London`, and leap years.
