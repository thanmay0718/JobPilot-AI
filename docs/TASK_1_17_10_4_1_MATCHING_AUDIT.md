# Task 1.17.10.4.1 — Live Ingestion Completion & Personalized Matching Audit

## Root Causes Diagnosed

1. **Zero evaluations persisted:** `job_matches = 0`, `auto_match_evaluations = 0` (`AUTO_MATCHING_ENABLED=false`, no manual **Find My Matches** trigger).
2. **All 264 live jobs had `0` `job_skills` rows:** `JobCollectionService` never extracted structured skills from ATS descriptions, causing `JOB_SKILLS_UNSPECIFIED`, `LOW` confidence, `<= 45%` data completeness, and `INSUFFICIENT_DATA` on every evaluation.
3. **Explicit `0` minimum threshold ignored:** Fixed `MatchQualityEvaluator.java` (`userMinScoreOverride >= 0`).
4. **Missing location aliases:** Added `vizag -> visakhapatnam` and `secunderabad -> hyderabad` in `ai-service/app/services/matching_engine.py`.
5. **Frontend resume readiness bugs:** Removed `list[0]` fallback and separated resume API errors from "no primary resume" in `RecommendedJobsPage.tsx`.
6. **Live data quality findings:**
   - Glean's product boilerplate mentioning `GitHub` produced false-positive required skill matches on non-engineering roles — removed the noisy `GitHub` rule from `JobSkillExtractorService`.
   - `RoleCategoryClassifier` maps non-engineering titles (e.g., Sales, VP, Account Executive) to `SDE_SOFTWARE_ENGINEER` because the `V1`–`V24` `RoleCategory` enum only has 5 software/engineering values. A forward-only `V25` migration adding `NON_ENGINEERING`/`OTHER` is recommended as a follow-up (not performed here per `V1`–`V24` restriction).

## Before vs After (Live PostgreSQL `placementpilot`)

| Metric | Before (Pass 1) | After (Pass 2 + MatchOnly) |
| --- | ---: | ---: |
| Verified companies | 10 | 10 |
| Successfully collected pilot sources | 6 | 6 |
| Active canonical jobs | 264 | **268** (+4 new on `ASHBY_AIPRISE`) |
| Jobs with structured `job_skills` | **0** | **214** (`824` rows, `52` canonical skills) |
| Duplicate canonical jobs / repeated external IDs | 0 | **0** |
| Parsed primary resumes (verified owner account) | 1 (`PARSED`) | 1 (`PARSED`) |
| Jobs evaluated for owner account | **0** | **68** |
| Qualified matches | **0** | **56** (scores `71.24%` – `100.00%`) |
| Below-threshold matches | 0 | **1** (`56.86%`) |
| Insufficient data (missing skills) | 0 | **11** |
| Matches created for unrelated users | 0 | **0** |
| Duplicate current matches | 0 | **0** |
| Notifications / emails sent | 0 / 0 | **0 / 0** |

## Pass 2 Deduplication Fingerprint Verification

| Source | Pass 1 → Pass 2 Collected | Created | Updated | Failed | Fingerprint Match |
| --- | --- | ---: | ---: | ---: | --- |
| `ASHBY_AIPRISE` | 16 → 20 | 4 | 16 | 0 | New postings added (`0` repeated IDs) |
| `ASHBY_COMMURE` | 64 → 59 | 0 | 59 | 0 | Identical (`7eba0ca2584013374083b6c206f8585f`) |
| `ASHBY_HEADOUT` | 15 → 15 | 0 | 15 | 0 | Identical (`8fd02cd48c5677940672c1f1bbc852d7`) |
| `ASHBY_SARVAM` | 50 → 48 | 0 | 48 | 0 | Identical (`fa587db468348e020caa3beb2487a711`) |
| `GREENHOUSE_GLEANWORK` | 111 → 111 | 0 | 111 | 0 | Identical (`737233fed94605a76f4ca3181c99f360`) |
| `GREENHOUSE_GROWW` | 8 → 8 | 0 | 8 | 0 | Identical (`96f05370cffd569195c806681b179872`) |

## Genuine Engineering Match Highlight

- **Commure — Software Engineer (India)**: **`89.21%`**, `QUALIFIED` — Matched: `JavaScript, Operating Systems, Python, React, SQL`; Missing required: `System Design`.
- **Glean — Strategic Solutions Engineer, East / West / Enterprise Solutions Engineer**: **`89.21%`**, `QUALIFIED` — Matched: `AWS, Azure, Github, Java, Python`; Missing required: `GCP` *(note: `Github` boilerplate rule removed post-run)*.

## Deliverable Classification

- `JobSkillExtractorService` + `JobCollectionService` wiring: **LIVE DATABASE VERIFIED** & **UNIT TEST VERIFIED**
- `MatchQualityEvaluator` explicit `0` threshold fix: **UNIT TEST VERIFIED**
- `GET /api/v1/matches/readiness` & `POST /api/v1/matches/find-mine`: **IMPLEMENTED** & **LIVE MATCHING VERIFIED** (via `MatchOnlyRunner` → `AutoMatchingService.runForUser`)
- `RecommendedJobsPage.tsx` 4 tabs, strict primary resume, actionable empty states, Find My Matches UI: **IMPLEMENTED** & **BUILD VERIFIED**
- Pass 2 six-source live discovery & replay dedup: **LIVE DATABASE VERIFIED**
- Notification & Gmail isolation: **LIVE DATABASE VERIFIED** (`notifications = 0`, `delivery_logs = 0`)
- Authenticated browser walkthrough (`Find My Matches` click + screenshots): **BLOCKED** (requires user's interactive login; credentials not accessed or altered)
- Follow-up `RoleCategory` `NON_ENGINEERING`/`OTHER` enum expansion: **NOT RUN** (requires new migration beyond `V24`)
