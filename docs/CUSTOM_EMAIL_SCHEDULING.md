# Custom Email Scheduling — JobPilot AI

Implemented in **Task 1.17.11.3** via [CustomScheduleCalculator.java](../backend/src/main/java/com/placementpilot/backend/notification/service/CustomScheduleCalculator.java) and [scheduleUtils.ts](../frontend/src/features/notifications/scheduleUtils.ts).

## Delivery Modes
- **`INSTANT`** — Exceptional qualified matches (`>= Math.max(userMinScore, immediateMinMatchScore)`, default `90%`), max `maxImmediatePerDay` (`2`/day).
- **`DAILY_DIGEST`** — Best `3` / `5` / `10` remaining qualified recommendations once per local day (default `09:00` in candidate's IANA timezone, fallback `Asia/Kolkata`).
- **`CUSTOM_SCHEDULE`** — Selected days (`MON`–`SUN` + `Every day` / `Weekdays` / `Weekends` / `MWF` presets) with up to 2 distinct `HH:MM` slots per day.
- **`HYBRID`** — Immediate exceptional matches plus scheduled digest for remaining qualified opportunities.
- **`EMAIL_DISABLED`** — Pauses recommended job emails while keeping in-app alerts, verification emails, and login security emails unaffected.

## DST & Quiet-Hours Policy
- **Spring-forward gap (nonexistent time):** resolves to the first valid instant after the transition.
- **Fall-back overlap (repeated hour):** resolves strictly to the earlier offset (`withEarlierOffsetAtOverlap()`) to prevent duplicate execution.
- **Quiet hours:** candidate-local `[start, end)` supporting overnight windows (e.g. `22:00` → `08:00`). Conflicts with digest times display an explicit warning without silently rewriting the user's chosen time.
- **Transactional independence:** Email verification, login security, password recovery, and account alerts never consult job-email schedules, quiet hours, or job-alert daily caps.

## Exclusive Delivery Routing & Slot Claiming (Task 1.17.11.5)
- `delivery_route` strictly isolates `INSTANT`, `DIGEST`, and `TRANSACTIONAL` across selection and atomic SQL claim (`tryClaimDeliveryByRoutes`).
- `GmailDigestDeliveryService.runScheduledPass(...)` has zero unscheduled fallback: it selects strictly due (`next_execution_at <= now`), enabled, unpaused users and atomically claims each slot via `NotificationPreferenceRepository.tryClaimScheduleSlot(...)` guarded by `schedule_version`.
- `HYBRID` mode routes `>= max(minMatchScore, instantMinMatchScore)` to `INSTANT`, remaining qualified openings to `DIGEST`, and reroutes overflow `INSTANT` matches to `DIGEST` when `maxImmediatePerDay` is reached.
- Pause/Resume preserves `delivery_mode`, `selected_days`, `delivery_times`, and `digest_size` independently and recalculates `next_execution_at` on resume.
