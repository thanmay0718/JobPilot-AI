# Bullet-Level Resume Improvement Coach — JobPilot AI

Implemented in `analyzeBulletStatements(...)` (`frontend/src/features/resumes/resumeEvidenceUtils.ts`) and rendered by `BulletCoachPanel` (`ResumeIntelligencePanels.tsx`).

## Observable Checks
- **Generic opening phrase:** Flags statements starting with `"worked on"`, `"helped with"`, `"responsible for"`, `"involved in"`, `"assisted with"`, or `"did "`.
- **Unclear individual action verb:** Flags statements not beginning with a concrete action verb.
- **Overly long statement:** Flags statements exceeding `36` words.
- **Missing outcome or purpose context:** Flags statements lacking a purpose/result cue (`to`, `enabling`, `improving`, `reducing`, `resulting`, `achieving`, `supporting`).

## Evidence-Safe Rules
- **Never** fabricates metrics (e.g., `40%`, `10,000 users`, revenue, cost savings, or team leadership claims).
- Suggested structures contain explicit placeholders (`[specific feature]`, `[technology]`, `[verified outcome]`).
- **Never** modifies the uploaded PDF or DOCX document.
- Users can copy individual template structures with one click.
