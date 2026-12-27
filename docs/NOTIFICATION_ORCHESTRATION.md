# Notification Orchestration — PlacementPilot AI (Task 1.12)

## 1. Overview & Architecture

The Notification Orchestration system converts **qualified** `job_matches` into personalized, deduplicated, delivery-ready `notifications` and channel-specific `notification_delivery_logs` records without sending any external Gmail or WhatsApp messages.

```mermaid
flowchart LR
    S["NotificationOrchestrationScheduler\n(enabled=false default)"] --> R["revalidatePendingDeliveries()\n(cancel disabled/stale/expired;\npromote due DEFERRED -> PENDING)"]
    S --> Q["Recent QUALIFIED Matches\n(bounded lookback & page size)"]
    Q --> E["NotificationEligibilityService\n(active user/job, latest, !stale,\nthreshold, enabled channels, key)"]
    E -->|Rejected| SK["Skip with DecisionReason"]
    E -->|Eligible| C["NotificationContentBuilder\n(deterministic, no AI call,\nno PII/resume text)"]
    C --> N["Save Notification\n(UNIQUE idempotency_key)"]
    N --> QH["QuietHoursEvaluator\n(IANA timezone [start, end))"]
    QH -->|Quiet / !immediate| DEF["DeliveryLog DEFERRED\n(scheduled_for UTC)"]
    QH -->|Allowed| PND["DeliveryLog PENDING\n(ready for future dispatch)"]
```

## 2. Eligibility Rules & Decision Reasons

A `JobMatch` generates a notification only when all of the following hold:
1. User account is `ACTIVE`.
2. Job status is `ACTIVE` and not eligible for 72h expiration.
3. Match is `is_latest = true` and `is_stale = false`.
4. `qualification_status == QUALIFIED` (reusing Task 1.11 `MatchQualityEvaluator`).
5. Match score satisfies the effective minimum threshold.
6. At least one notification channel (`EMAIL`, `WHATSAPP`, `IN_APP`) is enabled.
7. Deterministic `idempotency_key` does not already exist in `notifications`.

Decision reasons (`NotificationDecisionReason`):
`ELIGIBLE`, `ALREADY_NOTIFIED`, `USER_INACTIVE`, `JOB_INACTIVE`, `JOB_EXPIRED`, `MATCH_STALE`, `MATCH_NOT_LATEST`, `MATCH_NOT_QUALIFIED`, `BELOW_USER_THRESHOLD`, `CHANNEL_DISABLED`, `QUIET_HOURS`, `INSUFFICIENT_DATA`, `USER_PREFERENCES_NOT_SATISFIED`.

## 3. Threshold Precedence

1. `NotificationPreference.minMatchScore` (if preference row exists and is set; `0–100`)
2. `JobPreference.minMatchScore` (fallback if set and `> 0`)
3. `app.matching.auto.default-min-match-score` (global default: `75`)

## 4. Duplicate Notification Prevention Policy

- **Notification idempotency key** (enforced by `uq_notifications_idempotency_key`):
  - Initial opening: `JOB_MATCH_ALERT:<userId>:<jobId>`
  - Reposted opening (`repostCount > 0`): `JOB_MATCH_ALERT:<userId>:<jobId>:R<repostCount>`
  - **Never** keyed on `job_match_id`, so resume re-parsing, score changes, or algorithm version updates never trigger repeat alerts.
- **Channel delivery idempotency** (enforced by `uq_notification_delivery_idempotency_key` and `uq_notification_delivery_notif_channel`):
  - `<notificationIdempotencyKey>:<CHANNEL>` (`EMAIL`, `WHATSAPP`).
- Each match runs in an isolated `REQUIRES_NEW` transaction so a concurrent `DataIntegrityViolationException` increments `duplicatesPrevented` without rolling back unrelated notifications.

## 5. Quiet Hours & Timezone Handling

- Default timezone: `Asia/Kolkata`.
- Persisted timestamps: UTC `TIMESTAMPTZ`.
- Evaluation window: inclusive at `quietHoursStart`, exclusive at `quietHoursEnd` (`[start, end)`).
- Supports overnight windows crossing midnight (e.g., `22:00` → `07:00`) and same-day windows (e.g., `13:00` → `15:00`).
- During quiet hours, external channel deliveries (`EMAIL`, `WHATSAPP`) are stored as `DEFERRED` with `scheduled_for` set to the next allowed UTC instant (converted via `ZoneId` for DST safety).
- When `immediateEnabled = false`, external deliveries are stored as `DEFERRED` with `scheduled_for = null` (no silent discard).
- Before a `DEFERRED`/`PENDING` record can be dispatched, `revalidatePendingDeliveries()` cancels it (`CANCELLED` + `cancelled_reason`) if the user became inactive, job expired/inactive, channel was disabled, match became stale, or score fell below the current threshold.

## 6. API Endpoints (`/api/v1/notifications`)

All endpoints require Bearer JWT authentication and strictly scope data to the authenticated principal (`CustomUserDetails`):

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/api/v1/notifications/preferences` | Retrieve channel, threshold, timezone, and quiet-hours settings |
| `PUT` | `/api/v1/notifications/preferences` | Validate and upsert preferences (`minMatchScore` 0–100, IANA timezone, paired quiet hours) |
| `GET` | `/api/v1/notifications` | Paginated visible in-app notifications (`unreadOnly` filter, newest-first) |
| `GET` | `/api/v1/notifications/{notificationId}` | Retrieve single owned visible notification (`404` for other users/hidden) |
| `GET` | `/api/v1/notifications/unread-count` | Unread count (`0` when `inAppEnabled = false`) |
| `PATCH` | `/api/v1/notifications/{notificationId}/read` | Idempotent mark-as-read (sets `read_at` once) |
| `PATCH` | `/api/v1/notifications/read-all` | Idempotent mark-all-visible-as-read |

## 7. Configuration (`app.notifications.orchestration.*`)

| Property | Env Var | Default | Description |
| --- | --- | --- | --- |
| `enabled` | `NOTIFICATIONS_ORCHESTRATION_ENABLED` | `false` | Master switch for periodic scheduler |
| `initial-delay-ms` | `NOTIFICATIONS_INITIAL_DELAY_MS` | `90000` | Delay before first scheduled run |
| `poll-interval-ms` | `NOTIFICATIONS_POLL_INTERVAL_MS` | `300000` | Fixed delay between runs (5 min) |
| `batch-size` | `NOTIFICATIONS_BATCH_SIZE` | `25` | Bounded page size per query |
| `max-per-run` | `NOTIFICATIONS_MAX_PER_RUN` | `50` | Max qualified matches inspected per cycle |
| `lookback-hours` | `NOTIFICATIONS_LOOKBACK_HOURS` | `24` | Prevents historical alert floods when first enabled |

## 8. Future Gmail & WhatsApp Integration Boundaries

Future Task 1.13+ dispatchers can safely poll `notification_delivery_logs` where `delivery_status = 'PENDING'` (after revalidation) and update provider status without modifying notification creation, eligibility, or deduplication logic.
