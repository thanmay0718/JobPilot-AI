# Resume Intelligence Gap Audit (Task 1.17.8.3 Capability Matrix)

Audited on **2026-12-28** during **Task 1.17.9.1**. No `Task 1.17.8.3` entry exists in `docs/TASK_TRACKER.md`.

| Feature | Existing Implementation | Production Evidence | Test Coverage | Missing Behavior / Follow-Up |
|---|---|---|---|---|
| Explainable resume health scoring | Yes | `evaluateResumeHealth(...)` in `frontend/src/features/resumes/resumeIntelligenceUtils.ts` (`v1.0-deterministic`, 5 weighted dimensions) | `resumeIntelligenceUtils.test.mjs` | Server-side persistence of historical health reports not implemented |
| Category-level score breakdown | Yes | `HealthDimension[]` (`skills` 30%, `education` 20%, `evidence` 25%, `confidence` 15%, `cleanliness` 10%) | Unit tested | None for current parse |
| Fresh-graduate-safe scoring | Yes | `expCount > 0 \|\| projCount >= 2` yields `90`/`STRONG` without full-time roles | Unit tested | None |
| Internal ATS readability checks | Yes | `evaluateAtsReadability(...)` checks extractable text, format, skills, education, experience/projects, parser warnings | Unit tested | Does not measure PDF visual columns/tables/image density |
| Skill evidence detection | Partial | Extracted skills list from `ai-service` parser (`ResumeParseResult`) | `ai-service/tests/test_resume_parser.py` | Does not distinguish **skills listed in Skills section** vs **skills backed by project/experience bullets** |
| Profile skills vs resume skills diff | Partial | Both stored independently (`user_skills` vs `resume_parse_results`); zero profile overwrite | Integration tested | No dedicated UI diff view comparing manual profile skills vs parsed resume skills |
| Required vs preferred skill gaps | Yes | `match_explanations.details_json` + `CareerAnalyticsService.getSkills(...)` | `CareerAnalyticsAccuracyAndScaleIntegrationTest` | None for latest eligible active matches |
| Job-specific resume analysis | Partial | `POST /api/v1/matches/jobs/{jobId}` accepts optional `{ "resumeId": "..." }` | Backend integration tested | No dedicated Resume-tab job picker UI for ad-hoc tailoring preview |
| Non-primary resume analysis | Yes | `POST /api/v1/profile/resume/{id}/parse` + `GET .../parsed` works on any owned version | Integration tested | None |
| Resume-version-specific matching | Yes | `JobMatch.resume` FK + `V24` `resume_collections` | `ResumeVersionManagementIntegrationTest` | None |
| Personalized improvement recommendations | Yes | `buildImprovementSuggestions(...)` + `SkillPriorityItem` | Unit & integration tested | Bullet-level phrasing guidance deferred |
| Side-by-side resume comparison | Yes | `compareParsedResumes(...)` in `ResumesPage.tsx` + 2–3 version comparison in `AnalyticsPage.tsx` | Unit tested | None |
| Transparent scoring methodology | Yes | `version: 'v1.0-deterministic'`, explicit weights & `methodologyNote` fields | Documented | None |

> **Task 1.17.9.2 Update:** Implemented `POST /api/v1/matches/jobs/{jobId}/analyze` (side-effect-free job-specific analyzer), `JobSpecificAnalysisPanel`, `SkillEvidencePanel` (profile vs resume vs contextual evidence with explicit add-to-profile confirmation), `BulletCoachPanel` (evidence-safe coaching), and `resumeEvidenceUtils.ts` with strict false-positive guards (`Java`/`JavaScript`, `C`/`C++`/`C#`, `SQL`/`PostgreSQL`, `React`/`React Native`, `Spring`/`Spring Boot`, `Go`/`"go"`). Remaining follow-ups: server-side persistence of historical health reports, PDF visual layout/table parsing, and ad-hoc deep-link preselection from Discover/Recommended/Saved cards into the Resume analyzer tab.
