# Automation Readiness — JobPilot AI

**Current State:** `AUTOMATION DISABLED` (live services healthy; all background automation schedulers safely disabled by default).

## Effective Configuration Audit (`2026-12-28`)
| Flag | Effective Value | Source |
|---|---|---|
| `DISCOVERY_SCHEDULER_ENABLED` | `false` | Default (`application.properties`) |
| `AUTO_MATCHING_ENABLED` | `false` | Default (`application.properties`) |
| `NOTIFICATIONS_ORCHESTRATION_ENABLED` | `false` | Default (`application.properties`) |
| `GMAIL_ENABLED` | `false` | `backend/.env` |
| `GMAIL_DRY_RUN` | `false` | `backend/.env` |
| `GMAIL_VERIFICATION_ENABLED` | `true` | `backend/.env` |
| `GMAIL_LOGIN_EMAIL_ENABLED` | `false` | `backend/.env` |
| `GMAIL_JOB_ALERTS_ENABLED` | `false` | `backend/.env` |
| `GMAIL_RECIPIENT_ALLOWLIST` | Configured (`true`) | `backend/.env` (value not printed) |
| Gmail OAuth credentials | Configured (`true`) | `backend/.env` (values not printed) |

## Diagnostics Added (`scripts/start-jobpilot.ps1`)
`scripts/start-jobpilot.ps1 -CheckOnly` now classifies automation without printing any secrets:
- `AUTOMATION DISABLED` — schedulers and job alerts off.
- `AUTOMATION DRY RUN` — schedulers enabled with `GMAIL_DRY_RUN=true`.
- `AUTOMATION READY` — schedulers, `GMAIL_ENABLED=true`, `GMAIL_JOB_ALERTS_ENABLED=true`, credentials, and allowlist all configured with `GMAIL_DRY_RUN=false`.
- `AUTOMATION DEGRADED` — partial or inconsistent enablement.

## Safe Opt-In Activation Order (Requires Explicit User Approval)
1. Enable `DISCOVERY_SCHEDULER_ENABLED=true` and verify `ASHBY` + `GREENHOUSE` collection runs.
2. Enable `AUTO_MATCHING_ENABLED=true` with FastAPI `:8000` authenticated (`HTTP 200`).
3. Enable `NOTIFICATIONS_ORCHESTRATION_ENABLED=true` with `GMAIL_DRY_RUN=true` first.
4. Only after explicit owner approval for **one** allowlisted self-send, enable `GMAIL_ENABLED=true` + `GMAIL_JOB_ALERTS_ENABLED=true` + `GMAIL_DRY_RUN=false`.
