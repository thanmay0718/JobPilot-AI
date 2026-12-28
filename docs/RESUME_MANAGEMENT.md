# Resume Management & Intelligence — JobPilot AI

Implemented in `Stage B — Task 1.17.8` inside the authenticated `AppShell` under the **Resumes** navigation route (`resumes`).

## Capabilities
- **Overview:** Primary resume spotlight, `MatchRing` health score, parsing status, parser version, quick actions (`Re-analyze` / `Retry parsing`, `View analysis`, `View improvements`).
- **My Resumes:** Multi-resume library with **Upload**, **Analyze/Re-parse**, **Set primary** (`PUT /api/v1/profile/resume/{id}/primary` — marks previous latest matches stale & recalculates profile completion), and **Delete confirmation** (preserving historical application snapshots).
- **Analysis & ATS Readability:** Deterministic weighted health rubric (`resumeIntelligenceUtils.ts`, `v1.0-deterministic`, fresh-graduate safe), observable internal ATS readability checks (explicitly disclaims external ATS acceptance), and extracted skills.
- **Compare Resumes:** Side-by-side comparison of any 2 owned resumes showing health score delta and added/removed/shared skills (never auto-selects a winner).
- **Improvements:** Prioritized (`HIGH`, `RECOMMENDED`, `OPTIONAL`) evidence-based suggestions with zero fabricated qualifications or metrics.
