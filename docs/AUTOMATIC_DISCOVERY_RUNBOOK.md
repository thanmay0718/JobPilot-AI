# Automatic Discovery Runbook — Windows PowerShell

Safe commands to operate and inspect JobPilot AI local job discovery without modifying `.env` or enabling live emails.

## 1. Check Service Health & Readiness
```powershell
.\scripts\start-jobpilot.ps1 -Status
.\scripts\start-jobpilot.ps1 -CheckOnly
```

## 2. Check Read-Only PostgreSQL Coverage
```powershell
.\scripts\check-jobpilot-coverage.ps1
```

## 3. Start Standard Stack (All Automation Disabled by Default)
```powershell
.\scripts\start-jobpilot.ps1
```

## 4. Start Discovery-Only Mode (Process-Scoped Overrides)
```powershell
.\scripts\start-jobpilot.ps1 -DiscoveryOnly
```
- Sets `DISCOVERY_SCHEDULER_ENABLED=true` **only** for the launched Spring Boot process.
- Forces `AUTO_MATCHING_ENABLED=false`, `NOTIFICATIONS_ORCHESTRATION_ENABLED=false`, `GMAIL_ENABLED=false`, `GMAIL_DRY_RUN=true`, `GMAIL_VERIFICATION_ENABLED=false`, `GMAIL_LOGIN_EMAIL_ENABLED=false`, `GMAIL_JOB_ALERTS_ENABLED=false`.
- Does **not** modify `backend/.env`.
- The restricted launcher requests one scheduled pass per backend launch. It disables stale-run recovery and login mail overrides. The backend validates the allowlist and automation flags before scheduling.
- Leave the launcher open. In a second PowerShell window, run `.\scripts\check-jobpilot-coverage.ps1` until each expected new run has a terminal status. Check the start time and ID against the baseline. A healthy API does not establish that a collection completed.
- If any run is missing, failed or partial, follow [Discovery recovery](DISCOVERY_RECOVERY.md). Avoid rapid retries.

## 5. Start Controlled Match-Only Mode (Single-Candidate, No Discovery/Mail)
```powershell
.\scripts\start-jobpilot.ps1 -MatchOnly
# Or execute one bounded pass for a specific candidate UUID:
.\scripts\start-jobpilot.ps1 -MatchOnly -MatchUserId "<user-uuid>"
```
- Forces `DISCOVERY_SCHEDULER_ENABLED=false`, `AUTO_MATCHING_ENABLED=false`, `NOTIFICATIONS_ORCHESTRATION_ENABLED=false`, and all Gmail flags OFF (`GMAIL_DRY_RUN=true`).
- Cannot be combined with `-DiscoveryOnly`.

## 6. Stop Launcher-Owned Processes
```powershell
.\scripts\start-jobpilot.ps1 -Stop
```
Only stop verified launcher-owned processes. Prefer Ctrl+C in the original launcher window after all runs finish. For a second pass, honor provider cooldowns, confirm port 8080 is free, then repeat step 4. Compare both snapshots using [Job deduplication](JOB_DEDUPLICATION.md).
