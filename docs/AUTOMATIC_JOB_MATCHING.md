# Automatic Job Matching Engine — PlacementPilot AI (Task 1.11)

## 1. Overview & Workflow

The Automatic Job Matching Engine connects Task 1.7/1.8 job discovery and personalized filtering, Task 1.9 parsed resumes, and Task 1.10 explainable AI matching (`ai-service/POST /internal/v1/match/score`) without requiring manual user requests for every newly discovered job.

```mermaid
flowchart LR
    A["AutoMatchingScheduler\n(enabled=false by default)"] --> B["recoverStaleProcessing()\n(restart/crash recovery)"]
    A --> C["Due Retries\n(RETRY_SCHEDULED)"]
    A --> D["Active Candidates\n(bounded pages)"]
    D --> E["JobQueryService\n.findEligibleJobIds()\n(Task 1.8 rules)"]
    E --> F["AutoMatchingService\n.evaluatePair()"]
    F --> G["MatchInputFingerprintService\n(SHA-256 deterministic key)"]
    G -->|Unchanged & !stale| H["SKIPPED_UNCHANGED\n(0 AI calls)"]
    G -->|New / Stale / Changed| I["Mark PROCESSING\n(short TX)"]
    I --> J["AiMatchingClient\n(OUTSIDE DB TX)"]
    J -->|Retryable failure| K["RETRY_SCHEDULED\n(exponential backoff)"]
    J -->|Non-retryable failure| L["FAILED\n(bounded maxRetries)"]
    J -->|Success| M["persistIfFresh()\n(revalidate job + fingerprint)"]
    M -->|Changed / Expired| N["SUPERSEDED\n(obsolete result discarded)"]
    M -->|Fresh & Active| O["MatchQualityEvaluator\n+ Save JobMatch &\nMatchExplanation"]
```

## 2. Eligibility Rules

- **Candidate**: `AccountStatus.ACTIVE`, `UserProfile` exists, primary/latest `Resume` exists, and `ResumeParseResult.parseStatus == PARSED`. Missing or unparsed resumes are recorded as `SKIPPED` (`MISSING_RESUME` / `RESUME_NOT_PARSED`).
- **Job**: Reuses Task 1.8 `JobQueryService.findEligibleJobIds(userId, pageable)` (active status, role category, work mode, experience, salary, normalized preferred locations). Expired or inactive jobs are skipped.

## 3. Idempotency & Input Change Detection

`MatchInputFingerprintService` generates a deterministic SHA-256 hex digest over:
- `userId`, `jobId`, `resumeId`, `resumeParseResultId`, `parserVersion@parsedAt`, `algorithmVersion`
- Normalized, deduplicated, sorted candidate skills, experience months/status, resume confidence, graduation year, preferred roles/locations, remote preference, `hasParsedResume`
- Normalized job title, role category, sorted required/preferred skills, experience/graduation bounds, work mode, sorted normalized locations

Routine collection metadata (e.g., `lastSeenAt`, `collectedAt`) is **excluded**. Material changes in `JobCollectionService.refreshCanonicalJob(...)`, `ResumeParsingService`, `ProfileService`, `UserSkillService`, and `JobPreferenceService` mark latest matches `is_stale = true`.

## 4. Match Quality & Future Alert Qualification

`MatchQualityEvaluator` separates raw `matchScore` from alert suitability. It never modifies the approved Task 1.10 scoring weights (`SKILLS 55% [80/20]`, `ROLE 20%`, `EXPERIENCE 15%`, `LOCATION_WORK_MODE 10%`).

Evaluation order:
1. Inactive/expired job -> `INACTIVE_JOB`
2. Stale/non-latest match -> `STALE_MATCH`
3. Explicit `locationFit == MISMATCH` -> `LOCATION_MISMATCH`
4. Explicit `workModeFit == MISMATCH` -> `WORK_MODE_MISMATCH`
5. Explicit `experienceFit == MISMATCH` -> `EXPERIENCE_MISMATCH`
6. Missing candidate/job skill evidence -> `INSUFFICIENT_DATA`
7. `dataCompletenessScore < 70.00` (configurable) -> `INSUFFICIENT_DATA`
8. `confidenceLevel < MEDIUM` (configurable) -> `LOW_CONFIDENCE`
9. `matchScore < effectiveMinScore` (user override or default `75`) -> `BELOW_THRESHOLD`
10. Otherwise -> `QUALIFIED`

`UNKNOWN` factors are never treated as explicit mismatches. Non-qualified matches are still persisted in `job_matches` for visibility.

## 5. Concurrency & Transaction Boundaries

1. Read snapshot + compute `inputFingerprint` in a short read-only transaction.
2. Mark `auto_match_evaluations.status = PROCESSING` with `locked_at` in a short write transaction.
3. Call `ai-service` HTTP endpoint **outside** any database transaction.
4. In a short write transaction, reload the job (verify `ACTIVE` and unexpired) and recompute `inputFingerprint`. If either changed during the HTTP call, discard the result as `SUPERSEDED`.
5. `uq_job_matches_user_job_latest` prevents duplicate `is_latest=true` rows across concurrent manual and automatic requests.

## 6. Configuration (`app.matching.auto.*`)

| Property | Env Var | Default | Description |
| --- | --- | --- | --- |
| `enabled` | `AUTO_MATCHING_ENABLED` | `false` | Master switch for periodic scheduler |
| `initial-delay-ms` | `AUTO_MATCHING_INITIAL_DELAY_MS` | `60000` | Delay before first scheduled run |
| `poll-interval-ms` | `AUTO_MATCHING_POLL_INTERVAL_MS` | `300000` | Fixed delay between runs (5 min) |
| `batch-size` | `AUTO_MATCHING_BATCH_SIZE` | `25` | Bounded page size per query |
| `max-evaluations-per-run` | `AUTO_MATCHING_MAX_EVALUATIONS_PER_RUN` | `50` | Max AI evaluations per cycle |
| `max-retries` | `AUTO_MATCHING_MAX_RETRIES` | `3` | Max attempts for retryable failures |
| `retry-base-delay-seconds` | `AUTO_MATCHING_RETRY_BASE_DELAY_SECONDS` | `60` | Exponential backoff base |
| `processing-timeout-minutes` | `AUTO_MATCHING_PROCESSING_TIMEOUT_MINUTES` | `10` | Recovery timeout for stuck `PROCESSING` |
| `default-min-match-score` | `AUTO_MATCHING_MIN_SCORE` | `75` | Default qualification score threshold |
| `default-min-confidence` | `AUTO_MATCHING_MIN_CONFIDENCE` | `MEDIUM` | Minimum confidence for qualification |
| `default-min-data-completeness` | `AUTO_MATCHING_MIN_COMPLETENESS` | `70.00` | Minimum completeness % |
| `algorithm-version` | `AUTO_MATCHING_ALGORITHM_VERSION` | `v1.0.0-deterministic` | Active algorithm version |

## 7. Enabling Locally (PowerShell)

```powershell
$env:AUTO_MATCHING_ENABLED = "true"
$env:AI_SERVICE_BASE_URL = "http://localhost:8000"
$env:AI_SERVICE_API_KEY = "<your-local-dev-key>"
mvn -f backend/pom.xml spring-boot:run
```

To disable, set `$env:AUTO_MATCHING_ENABLED = "false"` (or omit it).
