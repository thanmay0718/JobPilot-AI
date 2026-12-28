# Skill Intelligence Analytics — JobPilot AI

## Provenance & Normalization
- Source: **Current latest `job_matches` + `match_explanations.details_json`** (`dataProvenance = "CURRENT_MATCHES"`).
- Deduplicates canonical `job_id` and repeated skill mentions within a job.
- Controlled alias mapping normalizes common spellings (`spring-boot`/`springboot` → `Spring Boot`, `reactjs`/`react.js` → `React`, `nodejs` → `Node.js`, `postgres` → `PostgreSQL`, `k8s` → `Kubernetes`) while strictly keeping **`Java`** and **`JavaScript`** separate.
- Distinguishes **required** vs **preferred** skills and frames gaps as **missing detected evidence** (not proof that a candidate lacks the skill).
- Never represents JobPilot's analyzed job sample as the entire employment market.
- Never automatically adds skills to the candidate profile.
