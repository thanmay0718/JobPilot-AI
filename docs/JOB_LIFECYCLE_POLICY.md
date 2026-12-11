# Job Lifecycle Policy — PlacementPilot AI

Implemented in `Job.java` and `JobLifecycleService.java`.

## 1. 72-Hour Staleness Expiration
- An `ACTIVE` canonical job becomes eligible for expiration (`JobStatus.EXPIRED`) only when:
  - `last_seen_at < evaluationTime - 72 hours` (`Job.EXPIRATION_STALENESS_THRESHOLD`), OR
  - `application_deadline < evaluationTime`.

## 2. Failure Isolation Guarantees
- **Failed source runs NEVER expire jobs**: HTTP 429, HTTP 5xx, timeouts, DNS failures, TLS errors, malformed JSON, and configuration errors record source health failures via `SourceHealthService` and mark the `JobCollectionRun` as `FAILED`, without touching `jobs.last_seen_at` or `jobs.status`.
- **Partial runs NEVER expire unseen jobs**: Mid-pagination failures (e.g. Lever 429 on page 2) abort as `FAILED` without marking unseen source records inactive.
- **Complete valid empty responses**: Mark `job_source_records.is_active_at_source = false` for unseen records of that source, while canonical `Job` expiration still waits for the controlled 72-hour `JobLifecycleService` sweep.
- **History preservation**: Historical jobs are never deleted, and `applications` records remain completely intact when a job expires.
