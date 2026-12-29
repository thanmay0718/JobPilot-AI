# Job Skill Extraction — JobPilot AI

## Audit of the 54 Active Jobs Without Extracted Skills
- **46 / 54** are genuinely **non-technical / non-engineering** postings (Sales, Account Executive, SDR, HR, Marketing, Legal, Finance, Video Editor, Events, Community, Business Development, Data Annotation, Technical Writing, etc.).
- **7 / 54** were Pass 1 openings from `ASHBY_COMMURE` (5) and `ASHBY_SARVAM` (2) not returned in Pass 2 when `JobSkillExtractorService` ran (still within the 72-hour freshness window).
- **1 / 54** is a technical role seen in Pass 2 with no matched catalog token (`Sarvam AI — Software Development Engineer 3, Governance, Risk and Compliance`).

## Disambiguation & Noise Guards (`JobSkillExtractorService`)
- `Java` ≠ `JavaScript`, `React` ≠ `React Native`, `Spring` ≠ `Spring Boot` (and ignores prose like `"Spring 2027"`), `SQL` ≠ `PostgreSQL` / `NoSQL`, `Go` ≠ English verb `"go"`, `Git` ≠ `GitHub`, `REST` ≠ English word `"rest"`.
- Removed noisy `GitHub` rule because SaaS integration boilerplate (e.g., Glean) produced false-positive required skill matches on non-engineering roles.
