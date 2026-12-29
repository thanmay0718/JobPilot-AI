# Live job ingestion

Task 1.17.10.4 covers two observed discovery passes on the same local PostgreSQL database. Each launch with `-DiscoveryOnly` permits one scheduled collection pass. The application stays available for inspection. A restart is required for the next pass.

| Source | Provider | Public board |
| --- | --- | --- |
| GREENHOUSE_GROWW | Greenhouse | groww |
| GREENHOUSE_GLEANWORK | Greenhouse | gleanwork |
| ASHBY_AIPRISE | Ashby | aiprise |
| ASHBY_COMMURE | Ashby | Commure |
| ASHBY_HEADOUT | Ashby | headout |
| ASHBY_SARVAM | Ashby | sarvam |

The process sets `DISCOVERY_ONLY` and both allowlist variables. Spring reads their explicit mappings in application.properties. A restricted scheduler requires all six codes and refuses a different set. Collection also checks each source's platform and tenant before scheduling a fetch. Manual single and bulk triggers respect source restrictions. The one-pass limit applies to the scheduler, so avoid manual triggers during measurement.

## Evidence for each pass

1. Follow [the launcher runbook](AUTOMATIC_DISCOVERY_RUNBOOK.md). Record the time and database counts before launch.
2. Compare new SCHEDULED run IDs and start times with the baseline. Eligibility, backoff or missing tenant configuration may prevent a source from running. Never substitute an older run for a missing one.
3. Inspect the provider log counters for raw, accepted and missing-identity rows when backend logs are available. The latest source HTTP status may belong to a newer run. Use the run timestamps to associate evidence.
4. Compare persisted records, changes, skipped items and duplicate flags. Review each partial or failed run. A successful HTTP response alone does not demonstrate ingestion.
5. Inspect candidate-visible results with an authorized session. Compare the same filters in the database and UI. Confirm transitions between result pages, job detail links and the job analysis picker without triggering applications or scoring.
6. Repeat after provider cooldowns and compare identities using [the replay checks](JOB_DEDUPLICATION.md).

No e-mail, matching, account preference changes or application submissions are part of this pilot. Pass 1 (`2026-12-28`, `264` active canonical jobs) and Pass 2 (`2026-12-29`, `268` active canonical jobs with `4` new `ASHBY_AIPRISE` postings, `0` failed, `0` duplicates, and `214` jobs populated with `824` structured `job_skills` rows) are both recorded in [the matching audit](TASK_1_17_10_4_1_MATCHING_AUDIT.md).
