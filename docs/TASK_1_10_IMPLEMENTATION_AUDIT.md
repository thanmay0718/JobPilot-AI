# Task 1.10 Implementation Audit — Explainable Resume-to-Job Matching

**Date:** 2026-12-27  
**Verdict:** **PASS**  
**Scope:** Verification, hardening, live PostgreSQL 18.3 migration validation, matching algorithm accuracy audit, and regression testing for **Task 1.10** only. (Task 1.11 was not started.)

---

## 1. Executive Summary

Task 1.10 (`POST /internal/v1/match/score`, `V18__add_match_explainability_and_confidence.sql`, `AiMatchingClient`, `JobMatchingService`, `MatchController`, and stale-match flagging in `ResumeParsingService`) has been audited, hardened, and verified against both automated test suites and live **PostgreSQL 18.3**.

During verification, **4 confirmed defects** were identified and fixed within Task 1.10 scope:
1. **Enum contract mismatch (`RemotePreference.HYBRID`)** in `ai-service/app/services/matching_engine.py` — backend sends `HYBRID`, engine only checked `HYBRID_OK`, causing `workModeFit = UNKNOWN` without recording unknown data.
2. **Invalid UUID path parameters returned HTTP `500`** because `GlobalExceptionHandler` lacked a `MethodArgumentTypeMismatchException` handler.
3. **External AI HTTP call executed inside `@Transactional`** in `JobMatchingService.scoreJobForUser`, holding a JDBC connection across network I/O and letting concurrent `uq_job_matches_user_job_latest` collisions surface as HTTP `500`.
4. **Shared H2 test isolation failure** in `JobMatchingIntegrationTest`, which leaked `skills.normalized_name = 'java'` into the in-memory DB and caused `SchemaPersistenceAndConstraintTest` to fail in full `mvn test`.

---

## 2. Files Inspected

### Backend (`backend/`)
- `src/main/resources/db/migration/V18__add_match_explainability_and_confidence.sql`
- `src/main/java/com/placementpilot/backend/matching/client/AiMatchingClient.java`
- `src/main/java/com/placementpilot/backend/matching/controller/MatchController.java`
- `src/main/java/com/placementpilot/backend/matching/dto/MatchDtos.java`
- `src/main/java/com/placementpilot/backend/matching/entity/JobMatch.java`
- `src/main/java/com/placementpilot/backend/matching/entity/MatchExplanation.java`
- `src/main/java/com/placementpilot/backend/matching/repository/JobMatchRepository.java`
- `src/main/java/com/placementpilot/backend/matching/service/JobMatchingService.java`
- `src/main/java/com/placementpilot/backend/profile/service/ResumeParsingService.java`
- `src/main/java/com/placementpilot/backend/common/exception/GlobalExceptionHandler.java`
- `src/main/java/com/placementpilot/backend/skill/entity/RemotePreference.java`
- `src/main/java/com/placementpilot/backend/skill/entity/PreferredLocation.java`
- `src/main/java/com/placementpilot/backend/job/entity/WorkMode.java`
- `src/main/java/com/placementpilot/backend/common/model/RoleCategory.java`
- `src/test/java/com/placementpilot/backend/matching/AiMatchingClientTest.java`
- `src/test/java/com/placementpilot/backend/matching/JobMatchingIntegrationTest.java`
- `src/test/java/com/placementpilot/backend/DatabaseFoundationTest.java`
- `src/test/java/com/placementpilot/backend/SchemaPersistenceAndConstraintTest.java`

### AI Service (`ai-service/`)
- `app/main.py`
- `app/schemas/matching.py`
- `app/services/matching_engine.py`
- `tests/test_match_api.py`
- `tests/test_matching_engine.py`

---

## 3. Files Modified & Reasons

| File | Change | Reason |
| --- | --- | --- |
| `ai-service/app/services/matching_engine.py` | Accepted `cand_wm in {"HYBRID", "HYBRID_OK"}` and appended `CANDIDATE_WORK_MODE_UNKNOWN` for unrecognized values | Fix confirmed backend `RemotePreference.HYBRID` contract mismatch and prevent silent unknown values |
| `ai-service/tests/test_matching_engine.py` | Added 3 regression tests (`HYBRID`/unknown mode, duplicate skills/aliases, resume without skills) | Prevent regression of confirmed defects and edge cases |
| `backend/src/main/java/com/placementpilot/backend/common/exception/GlobalExceptionHandler.java` | Added `MethodArgumentTypeMismatchException` handler returning HTTP `400 BAD_REQUEST` | Invalid UUID path parameters previously fell through to HTTP `500` |
| `backend/src/main/java/com/placementpilot/backend/matching/service/JobMatchingService.java` | Split `scoreJobForUser` into read-only `TransactionTemplate`, non-transactional `aiMatchingClient.scoreMatch(...)`, and write `TransactionTemplate` with `DataIntegrityViolationException` -> `ResourceConflictException` (`409`) | Avoid holding DB connections across external HTTP I/O (per ADR-017) and handle concurrent `uq_job_matches_user_job_latest` collisions cleanly |
| `backend/src/test/java/com/placementpilot/backend/matching/JobMatchingIntegrationTest.java` | Used unique `normalizedName` (`java-match-<suffix>`) in `seedActiveJob()`; added assertions for AI failure non-corruption, invalid UUID -> `400`, and missing job/match -> `404` | Fix shared H2 isolation failure causing `SchemaPersistenceAndConstraintTest` error and cover error paths |
| `docs/TASK_TRACKER.md` | Updated Task 1.10 status with live PostgreSQL 18.3 and final test results | Keep task tracking synchronized with observed evidence |

---

## 4. Live PostgreSQL 18.3 Verification (`V18`)

Verified against live **PostgreSQL 18.3** (`jdbc:postgresql://localhost:5432/placementpilot`) by repackaging the current backend JAR and starting with `--app.discovery.collection.scheduler-enabled=false --app.discovery.collection.stale-run-recovery-enabled=false`. No databases were dropped, truncated, or reset, and no `V1`–`V17` migrations were modified.

- **Flyway validation & migration:**
  - `Successfully validated 18 migrations (execution time 00:00.237s)`
  - `Current version of schema "public": 17`
  - `Migrating schema "public" to version "18 - add match explainability and confidence"`
  - `Successfully applied 1 migration to schema "public", now at version v18 (execution time 00:00.152s)`
  - All 18 rows in `public.flyway_schema_history` (`V1`–`V18`, including PostgreSQL-only `V12`) have `success = t`.
- **Hibernate schema validation (`ddl-auto=validate`) & Actuator health:**
  - `Started PlacementPilotBackendApplication in 35.514 seconds`
  - `/actuator/health` returned `{"status":"UP","components":{"db":{"status":"UP",...}}}`.
- **Columns verified:**
  - `job_matches.confidence_level` (`varchar(20) NOT NULL DEFAULT 'LOW'`)
  - `job_matches.data_completeness_score` (`numeric(5,2) NOT NULL DEFAULT 0`)
  - `job_matches.resume_id` (`uuid NULL`)
  - `job_matches.resume_parse_result_id` (`uuid NULL`)
  - `match_explanations.details_json` (`text NULL`)
- **Constraints & index verified:**
  - `fk_job_matches_resume`: `FOREIGN KEY (resume_id) REFERENCES resumes(id) ON DELETE SET NULL`
  - `fk_job_matches_resume_parse_result`: `FOREIGN KEY (resume_parse_result_id) REFERENCES resume_parse_results(id) ON DELETE SET NULL`
  - `chk_job_matches_confidence_level`: `CHECK (confidence_level IN ('HIGH', 'MEDIUM', 'LOW'))`
  - `chk_job_matches_completeness_score`: `CHECK (data_completeness_score >= 0 AND data_completeness_score <= 100)`
  - `uq_job_matches_user_job_latest`: `UNIQUE INDEX ... ON public.job_matches (user_id, job_id) WHERE (is_latest = true)`
- **Constraint enforcement test (inside rolled-back `BEGIN; ... ROLLBACK;` transaction):**
  - `PASS: chk_job_matches_confidence_level rejected INVALID`
  - `PASS: chk_job_matches_completeness_score rejected 105`
  - `PASS: chk_job_matches_completeness_score rejected -5`
  - `PASS: historical + latest match rows and explanation details_json inserted`
  - `PASS: uq_job_matches_user_job_latest rejected duplicate is_latest=true`

---

## 5. Matching Algorithm Audit

Verified documented scoring weights in `ai-service/app/services/matching_engine.py` (`v1.0.0-deterministic`):
- **Skills (`55%`)**: Required `80%` / Preferred `20%` of skills score; duplicates and aliases normalized and deduplicated; preferred skills already in required are excluded from preferred to avoid double counting.
- **Role relevance (`20%`)**: Exact category match `100`, title keyword partial match `65`, mismatch `20`.
- **Experience (`15%`)**: In range `100`, below min by `<= 1.0` yr partial (`max(50, 100 - gap*40)`), below min by `> 1.0` yr mismatch `20`, above max partial `70`.
- **Location & work mode (`10%`)**: City aliases normalized (`Bangalore` ↔ `Bengaluru`, etc.); remote jobs satisfy location fit; unknown sub-factors excluded.
- **Unknown-factor exclusion**: Only factors with non-null scores enter the denominator; `dataCompletenessScore` equals known weight sum (`0–100`).
- **Confidence**: `HIGH` if `dataCompletenessScore >= 85` and resume confidence not in `{LOW, UNKNOWN}`; `MEDIUM` if `>= 55`; else `LOW`.
- **Determinism & bounds**: All scores clamped to `[0, 100]` and rounded to 2 decimal places; identical inputs yield identical output.

---

## 6. End-to-End Scenario Results (Synthetic Candidate)

Candidate: `JAVA_BACKEND_DEVELOPER`, Fresher (`0` months, `ESTIMATED`), B.Tech (`2025`), Skills: `Java, Spring Boot, REST APIs, PostgreSQL, ReactJS, Git, OOP, Data Structures`, Preferred locations: `Hyderabad, Bengaluru, Remote`, `remotePreference=ANY` (unless noted).

| # | Scenario | Match Score | Skills Score | Role Score | Completeness | Confidence | Experience / Loc / WM | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Java Backend Developer (high relevance) | **94.50** | 90.00 | 100.00 | 100% | HIGH | MATCHED / MATCHED / MATCHED | PASS |
| 2 | Java Full Stack Developer (partial overlap) | **73.20** | 64.00 | 65.00 | 100% | HIGH | MATCHED / MATCHED / MATCHED | PASS |
| 3 | Python ML Engineer (minimal overlap) | **21.67** | 6.67 | 20.00 | 100% | HIGH | PARTIAL / MISMATCH / MATCHED | PASS |
| 4 | Senior Java Developer (5+ yrs) | **66.00** | 60.00 | 100.00 | 100% | HIGH | MISMATCH / MATCHED / MATCHED | PASS |
| 5 | Entry-level Software Engineer (freshers) | **84.00** | 100.00 | 20.00 | 100% | HIGH | MATCHED / MATCHED / MATCHED | PASS |
| 6 | Job with incomplete requirements | **0.00** | 0.00 | 0.00 | 0% | LOW | UNKNOWN / UNKNOWN / UNKNOWN | PASS |
| 7 | Resume with missing experience | **100.00** | 100.00 | 100.00 | 85% | HIGH | UNKNOWN / MATCHED / MATCHED | PASS |
| 8 | Job with incompatible location (Chennai onsite) | **95.00** | 100.00 | 100.00 | 100% | HIGH | MATCHED / MISMATCH / MATCHED | PASS |
| 9 | Remote job (`REMOTE_ONLY`) | **100.00** | 100.00 | 100.00 | 100% | HIGH | MATCHED / MATCHED / MATCHED | PASS |
| 10 | Duplicate skills & aliases | **94.50** | 90.00 | 100.00 | 100% | HIGH | MATCHED / MATCHED / MATCHED | PASS |
| 11 | Resume with no identifiable tech skills | **100.00*** | 0.00 | 100.00 | 45% | LOW | MATCHED / MATCHED / MATCHED | PASS (flagged) |
| 12 | Re-parse marks previous match stale + history preserved | Verified via `JobMatchingIntegrationTest` | — | — | — | — | `is_stale=true`, new row `is_latest=true`, history size 2 | PASS |
| Extra | Backend enum `RemotePreference.HYBRID` | Verified post-fix by `test_backend_remote_preference_hybrid_and_unknown_work_mode` | — | — | — | HIGH | `workModeFit=MATCHED`, `unknownData=[]` | PASS (fixed) |

\*In Scenario 11, excluding the `UNKNOWN` `SKILLS` factor (55% weight) leaves `ROLE` (100), `EXPERIENCE` (100), and `LOCATION_WORK_MODE` (100) as the denominator (45% completeness), producing `100.00` with **`LOW` confidence** and `CANDIDATE_SKILLS_UNSPECIFIED` in `unknownData`. This matches the approved unknown-factor exclusion specification, though downstream ranking/notification logic in Task 1.11 should gate on `confidenceLevel` / `dataCompletenessScore` rather than raw `matchScore` alone.

---

## 7. Automated Test Results

### Baseline (before fixes)
- **AI Service (`python -m pytest -v`):** `14 passed` (4.32s)
- **Backend (`mvn test`, H2 `MODE=PostgreSQL`):** `Tests run: 110, Failures: 0, Errors: 1, Skipped: 0` (`SchemaPersistenceAndConstraintTest` failed due to `JobMatchingIntegrationTest` polluting `skills.normalized_name = 'java'`)

### Final (after fixes)
- **AI Service (`python -m pytest -v`):** **`17 passed` in 3.23s** (0 failed, 0 errors, 0 skipped)
- **Backend (`mvn test`, H2 `MODE=PostgreSQL`):** **`Tests run: 111, Failures: 0, Errors: 0, Skipped: 0`** — `BUILD SUCCESS` (2m37s)

---

## 8. Remaining Risks & Limitations

1. **Unknown-factor exclusion + high raw score (`Scenario 11`):** When a candidate has zero identifiable skills, `SKILLS` (55%) is excluded so remaining matching metadata can yield `100.00` with `LOW` confidence (`45%` completeness). Task 1.11 must enforce minimum `confidenceLevel` / `dataCompletenessScore` before sending alerts.
2. **AI service unavailability HTTP status:** `JobMatchingService` currently throws `BusinessValidationException` (`400 BAD_REQUEST`) on `AI_SERVICE_UNAVAILABLE` / `AI_SERVICE_NOT_CONFIGURED`. Consider mapping upstream outages to `503 SERVICE_UNAVAILABLE` in a future API refinement.
3. **Additional skill aliases:** `OOP` ↔ `Object-Oriented Programming` and `Data Structures` ↔ `DSA` are not currently in `SKILL_ALIASES`.
4. **Live backend + AI-service HTTP E2E:** Verified independently via MockMvc + mocked `AiMatchingClient`, `AiMatchingClientTest` (`MockRestServiceServer`), FastAPI `TestClient`, and live PostgreSQL 18.3 Flyway/Hibernate/constraint checks; a full multi-process live HTTP run (Spring Boot -> FastAPI -> PostgreSQL 18.3) was not started to avoid leaving test users/jobs in the dev DB.

---

## 9. Readiness for Task 1.11

**Ready** to proceed to **Task 1.11** upon explicit user approval, provided Task 1.11 gates automatic match notifications on `confidenceLevel` / `dataCompletenessScore` (not raw `matchScore` alone) and honors `is_stale` / `is_latest` invariants.
