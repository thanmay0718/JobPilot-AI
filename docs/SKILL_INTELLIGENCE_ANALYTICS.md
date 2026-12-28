# Skill Intelligence Analytics — JobPilot AI

## Provenance & Normalization
- Source: **Current eligible latest `job_matches` (`latest = true AND stale = false AND job.status = ACTIVE`) + `match_explanations.details_json`** (`dataProvenance = "CURRENT_MATCHES"`). Valid below-threshold matches are retained for useful skill-gap evidence; stale matches and inactive/expired jobs are strictly excluded.
- Explanations and `job_locations` (for alias-aware location filtering) are fetched in bounded SQL `IN` batches (`<= 200`).
- Applies `generatedAt` date-range filtering alongside company, role, location alias, employment type, work mode, and resume filters.
- Deduplicates canonical `job_id` and repeated skill mentions within a job.
- Controlled alias mapping normalizes common spellings (`spring-boot`/`springboot` → `Spring Boot`, `reactjs`/`react.js` → `React`, `nodejs` → `Node.js`, `postgres` → `PostgreSQL`, `k8s` → `Kubernetes`) while strictly keeping **`Java`** and **`JavaScript`** separate.
- Distinguishes **required** vs **preferred** skills and frames gaps as **missing detected evidence** (not proof that a candidate lacks the skill).
- Never represents JobPilot's analyzed job sample as the entire employment market.
- Never automatically adds skills to the candidate profile.
