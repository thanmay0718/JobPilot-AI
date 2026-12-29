# Resume Skill Evidence — JobPilot AI

Implemented in `frontend/src/features/resumes/resumeEvidenceUtils.ts` (`Task 1.17.9.2`).

## Controlled Alias Normalization
`ReactJS` → `React`, `NodeJS` → `Node.js`, `Postgres` → `PostgreSQL`, `SpringBoot` → `Spring Boot`, `K8s` → `Kubernetes`, `Golang` → `Go`, `Core Java` / `Java 17` / `Java 21` → `Java`.

## False-Positive Guards (`textContainsSkillEvidence`)
- **`Java` vs `JavaScript`:** Negative lookahead prevents `Java` from matching `JavaScript`.
- **`C` vs `C++` vs `C#` vs ordinary words:** Exact punctuation/whitespace boundaries exclude `C++`, `C#`, and words like `code` or `cloud`.
- **`SQL` vs `PostgreSQL` / `MySQL` / `NoSQL`:** Negative lookbehind prevents false matches.
- **`React` vs `React Native`:** Negative lookahead prevents `React` from matching `React Native`.
- **`Spring` vs `Spring Boot`:** Negative lookahead prevents `Spring` from matching `Spring Boot`.
- **`Go` vs English verb `"go"`:** Case-sensitive token check requiring `Go`/`Golang`.

## Evidence Levels
- `PROJECT_EVIDENCE` — detected in parsed project title, summary, or `techStack`.
- `EXPERIENCE_EVIDENCE` — detected in parsed experience title, company, or `descriptionSummary`.
- `EDUCATION_EVIDENCE` — detected in parsed education entry.
- `LISTED_ONLY` — present in parsed Skills section without contextual project/experience excerpt.
- `NOT_DETECTED` — absent from parsed resume output (never proves the candidate lacks the skill).

Adding any resume-detected skill to `user_skills` always requires explicit user confirmation.
