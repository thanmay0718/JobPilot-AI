# Matching Troubleshooting — JobPilot AI

| Symptom / State | Cause | Action |
| --- | --- | --- |
| `NO_ACTIVE_JOBS` | No active openings collected yet | Run `.\scripts\start-jobpilot.ps1 -DiscoveryOnly` |
| `NO_PRIMARY_RESUME` | No resume marked `is_primary=true` | Open **Resumes** and designate a primary resume |
| `RESUME_PARSING_FAILED` | Primary resume failed parsing | Click **Retry parsing** or upload a text-based PDF/DOCX |
| `RESUME_NOT_PARSED` | Primary resume has not been parsed | Click **Parse** in **Resumes** |
| `AI_SERVICE_UNAVAILABLE` | FastAPI `:8000` unreachable or key mismatch | Run `.\scripts\start-jobpilot.ps1 -Status` and verify `authCheck=True (HTTP 200)` |
| `MATCHING_NOT_STARTED` | Active jobs exist, `0` evaluated matches | Click **Find My Matches** or run `.\scripts\start-jobpilot.ps1 -MatchOnly -MatchUserId <uuid>` |
| `BELOW_THRESHOLD` | Evaluated jobs are below `minMatchScore` | Switch to **All Evaluated** / **Below Threshold** or review preferences |
| `INSUFFICIENT_DATA` | Job description has no structured technical skills | Inspect job description; missing evidence is never fabricated as `QUALIFIED` |
| `409 Conflict` on `find-mine` | Matching already in progress for this user | Wait for the active pass to complete before retrying |
| Senior/sales titles rated `SDE_SOFTWARE_ENGINEER` | Legacy 5-value `RoleCategory` enum defaults unknown titles to `SDE_SOFTWARE_ENGINEER` | Check title and `experience_min_years`; tracked for future `V25` migration |
