# Source Health Policy — PlacementPilot AI

## 1. Health States (`SourceHealthStatus`)
- **`HEALTHY`**: Last check/fetch succeeded (`consecutive_failure_count = 0`).
- **`DEGRADED`**: `1–2` consecutive failures (`is_active` remains `true`).
- **`FAILING`**: `>= 3` consecutive failures (`is_active` remains `true`; eligible for exponential backoff retry unless manually disabled).
- **`DISABLED`**: Explicitly disabled by an administrator (`is_active = false`); excluded from scheduling.
- **`UNKNOWN`**: Newly registered source not yet checked.

## 2. Transition Rules (`SourceHealthService`)
1. **Success**: Resets `consecutive_failure_count = 0`, updates `last_success_at`, `last_http_status`, `last_response_duration_ms`, and sets `HEALTHY`.
2. **Failure**: Increments `failure_count` and `consecutive_failure_count`, records `last_failure_at`, `last_http_status`, and sanitized `last_error` / `last_error_category`. Temporary failures never permanently disable a source.
3. **Manual Re-Enable**: Admins can toggle `active = true` via `PATCH /api/v1/admin/company-sources/{sourceId}/status` or `PATCH /api/v1/admin/job-sources/{id}/status`.

## 3. Job Lifecycle Protection
- **A failed source check or fetch NEVER expires existing canonical jobs (`jobs`).**
- Job expiration continues to be governed strictly by successful source observations and the 72-hour `last_seen_at` policy.
