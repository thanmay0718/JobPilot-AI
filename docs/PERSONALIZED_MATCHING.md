# Personalized Matching — JobPilot AI

Authoritative guide to single-candidate personalized matching implemented in **Task 1.17.10.4.1**.

## Architecture & APIs

- **`GET /api/v1/matches/readiness`** — Returns real backend state (`NO_ACTIVE_JOBS`, `NO_PRIMARY_RESUME`, `RESUME_PARSING_FAILED`, `RESUME_NOT_PARSED`, `AI_SERVICE_UNAVAILABLE`, `MATCHING_IN_PROGRESS`, `MATCHING_NOT_STARTED`, `BELOW_THRESHOLD`, `READY`) and counts. Never falls back to an arbitrary first resume.
- **`POST /api/v1/matches/find-mine`** — Bounded, user-scoped matching using the authenticated candidate's actual `PARSED` primary resume via `AutoMatchingService.runForUser(userId)`. Uses an in-process per-user concurrency guard (`409 Conflict` on duplicate concurrent calls), executes external AI HTTP calls outside DB transactions, never dispatches notifications or emails, and returns exact counts (`evaluated`, `qualified`, `belowThreshold`, `ineligible`, `alreadyCurrent`, `failed`, `obsoleteDiscarded`, `durationMs`).
- **`GET /api/v1/matches`** — Server-side paginated recommendations supporting `qualifiedOnly=true`, `belowThresholdOnly=true`, `savedOnly=true`, search, location, work mode, employment type, confidence, `minScore`, `postedAfter`, and deterministic sorting.
- **`POST /api/v1/matches/jobs/{jobId}`** — Persists a single versioned match snapshot (preserving history).
- **`POST /api/v1/matches/jobs/{jobId}/analyze`** — Side-effect-free analyzer for comparing specific resume versions without persisting matches or triggering notifications.

## Deterministic Job Skill Extraction

`JobSkillExtractorService` extracts structured `job_skills` (`REQUIRED` / `PREFERRED`) from real ATS job descriptions using strict word boundaries and disambiguation guards (`Java` vs `JavaScript`, `React` vs `React Native`, `Spring` vs `Spring Boot`, `SQL` vs `PostgreSQL`, `Node.js` vs `NodeJS`, `Go` vs English verb `"go"`, and excluding noisy `GitHub` product-integration boilerplate).

## Safety Guarantees

- Background auto-matching remains **disabled by default** (`AUTO_MATCHING_ENABLED=false`).
- `-DiscoveryOnly` and `-MatchOnly` are mutually exclusive and force notifications and Gmail delivery OFF.
- No unrelated user accounts are evaluated.
- Explicit user `minMatchScore = 0` is respected (`>= 0`).
