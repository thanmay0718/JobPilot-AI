# Task 1.17.10.4 | Controlled live ingestion

**Blocked on live verification.** Two PostgreSQL collection cycles and authenticated candidate screens still require evidence. No historical feed counts have been substituted.

## Implemented

- Explicit environment mappings, a validated six-source pilot and platform/tenant checks. The launcher disables unrelated workers, mail channels and stale-run recovery for the child process.
- Discovery-only runs one scheduled collection pass and one restricted deadline sweep. It does not schedule repeat fetches during the same process lifetime. Normal scheduling remains available outside the pilot.
- Restricted refreshes reject existing canonical records that have no source history or include other boards. Partial item processing skips reconciliation. During a restricted pass even complete feeds leave unseen observations unchanged.
- Same-board vacancies with different IDs and canonical URLs stay separate. A Greenhouse requisition query parameter survives tracking cleanup. New checks exercise role boundaries, location aliases and explicit experience ranges.
- The read-only coverage SQL includes the last two scheduled runs by source, assignment fingerprints and visible job distributions. Live execution of that SQL remains unverified.

## Live checks

| Command | Exit | Elapsed | Observation |
| --- | ---: | ---: | --- |
| Launcher -Status | 2 | 18.50 s | No listener reported for 8000, 8080 or 5173. PostgreSQL unreachable |
| Launcher -CheckOnly | 1 | 6.19 s | Failed PostgreSQL preflight |
| check-jobpilot-coverage.ps1 | 1 | 6.28 s | psql connection timeout on 127.0.0.1 port 5432 |
| Launcher -DiscoveryOnly | 1 | 5.03 s | Requested matching off, orchestration off and Gmail dry-run. Exited before backend startup |

PostgreSQL 18 pg_ctl reported no running server. Windows denied access to query the postgresql-x64-18 service. Both public API hostnames failed DNS resolution with error 11001 on requests for Groww, Glean, AiPrise, Commure, Headout and Sarvam. No HTTP status, raw payload, collection run or live rejection count is available for any of these sources.

| Metric | Baseline | Cycle 1 | Cycle 2 |
| --- | --- | --- | --- |
| Verified companies | Unknown | Not run | Not run |
| Successful sources | Unknown | Not run | Not run |
| Canonical jobs | Unknown | Not run | Not run |
| Active openings | Unknown | Not run | Not run |
| Internships | Unknown | Not run | Not run |
| Full-time roles | Unknown | Not run | Not run |
| Fresher-eligible roles | Unknown | Not run | Not run |
| Unknown employment type | Unknown | Not run | Not run |
| Duplicate records | Unknown | Not run | Not run |
| Unexpected expirations | Unknown | Not run | Not run |
| Emails sent | Historical total unknown | No dispatch | No dispatch |

No local development database ingestion, real messages, job applications or authenticated UI actions occurred. No reliable current openings, skills ranking, role counts, links or screenshots can be reported. No permanent configuration, Flyway migrations or user preferences were changed.

## Automated checks

| Check | Observed result | Exit |
| --- | --- | ---: |
| Maven full suite with test agent | 235 total, 233 passed, 0 failures, 0 errors, 2 skipped. Maven 03:46, wall 03:52.43 | 0 |
| DiscoveryPilotTest within Maven | 5 passed in 1.048 s | 0 |
| JobDeduplicationAndLifecycleTest within Maven | 8 passed in 8.154 s | 0 |
| AI pytest | 17 passed in 3.74 s | 0 |
| Frontend Node tests | 26 passed, 0 failed or skipped in 1.557 s | 0 |
| TypeScript and Vite build | Vite 4.98 s, full command 30.63 s | 0 |
| PowerShell syntax and git diff --check | No parser or whitespace errors | 0 |

The initial focused test process stalled during dynamic attachment. Windows denied access to the Java attach pipe. The successful full run used JDK 21.0.10 and the already installed test agent at JVM startup.

```powershell
mvn -f backend/pom.xml test "-DargLine=-javaagent:$env:USERPROFILE/.m2/repository/net/bytebuddy/byte-buddy-agent/1.15.11/byte-buddy-agent-1.15.11.jar"
```

The skips were one each in GmailLiveSmokeTest and GmailQueueSmokeTest. The suite logged DNS failures for Lever and Ashby. These automated checks exercise fixtures and local test storage. They cannot establish provider availability or local PostgreSQL ingestion.

## Recovery

Use [the recovery checks](DISCOVERY_RECOVERY.md) and [the runbook](AUTOMATIC_DISCOVERY_RUNBOOK.md). Capture a fresh baseline, two bounded runs, per-source totals and authenticated desktop/mobile evidence before closing this task. Keep matching and delivery disabled.
