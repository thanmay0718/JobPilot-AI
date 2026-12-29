# Recommended Jobs Recovery — JobPilot AI

Root-cause summary and exact Windows PowerShell 5.1 recovery guide for empty or unavailable **Recommended Jobs**.

## Root Causes Identified (Task 1.17.10.4.1)

1. **No jobs had ever been evaluated:** `job_matches = 0` and `auto_match_evaluations = 0` because `AUTO_MATCHING_ENABLED=false` by default and no manual **Find My Matches** action existed.
2. **All 264 previously ingested live jobs had `0` rows in `job_skills`:** `JobCollectionService` never extracted structured skills from job descriptions. Every job evaluation emitted `JOB_SKILLS_UNSPECIFIED`, capping data completeness at `≤ 45%` (`LOW` confidence) and classifying every match as `INSUFFICIENT_DATA`.
3. **Explicit `0` minimum threshold bug:** `MatchQualityEvaluator` checked `userMinScoreOverride > 0`, ignoring an explicit user threshold of `0`. Fixed to `userMinScoreOverride >= 0`.
4. **Missing location aliases:** `ai-service/app/services/matching_engine.py` lacked `vizag -> visakhapatnam` and `secunderabad -> hyderabad`. Added both.
5. **Frontend resume readiness bugs:** `RecommendedJobsPage.tsx` fell back to `list[0]` when no primary resume existed and treated resume API failures as "no resume". Both are now fixed using strict primary lookup and authoritative `GET /api/v1/matches/readiness`.
6. **Follow-up quality findings observed in live data:**
   - `RoleCategoryClassifier` defaults non-engineering titles (e.g., Sales, Account Executive, VP) to `SDE_SOFTWARE_ENGINEER` because `RoleCategory` only contains 5 software/engineering enum values. Adding `OTHER` / `NON_ENGINEERING` requires a future approved forward-only migration (`V25`).
   - Company integration boilerplate mentioning `GitHub` inflated Glean matches; the noisy `GitHub` extraction rule was removed from `JobSkillExtractorService`.

## Recovery Commands (Windows PowerShell 5.1)

```powershell
# 1. Check live service & DB readiness
.\scripts\start-jobpilot.ps1 -Status
.\scripts\check-jobpilot-coverage.ps1

# 2. Run one bounded live discovery pass (6 approved sources only, matching/mail OFF)
.\scripts\start-jobpilot.ps1 -DiscoveryOnly

# 3. Run controlled single-candidate matching (discovery/notifications/Gmail OFF)
.\scripts\start-jobpilot.ps1 -MatchOnly -MatchUserId "<your-user-uuid>"

# 4. Stop launcher-owned processes
.\scripts\start-jobpilot.ps1 -Stop
```

Or launch with `.\scripts\start-jobpilot.ps1 -MatchOnly` and click **Find My Matches** in **Recommended Jobs**.
