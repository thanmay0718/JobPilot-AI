# Career Analytics Workspace — JobPilot AI

Implemented in **Task 1.17.9** as a strictly authenticated, read-only Career Analytics workspace (`GET /api/v1/analytics/*`) powered by real user records across PostgreSQL (`V1`–`V24`, zero new migrations).

## Sections
- **Overview:** 9 KPI cards with previous-period deltas, compact trend sparklines, explicit milestone progress, and top next actions.
- **Applications:** Daily/Weekly/Monthly activity timeline with previous-period overlay, explicit independent milestones, outcome donut chart, 26-week submission consistency heatmap, and current status distribution.
- **Interviews:** Round counts (distinct from application counts), breakdown across all 9 `InterviewRoundType` enums, median submission→first interview and interview→offer timings, and recent recorded feedback.
- **Resumes:** Per-version performance using historical application snapshots (`snapshot_resume_name`, `snapshot_match_score`), deleted resume retention, unattributed apps grouped as `Not recorded`, low-sample warnings (`< 5` submitted), and 2–3 version side-by-side comparison.
- **Skills:** Deduplicated canonical job skill demand, required skill coverage, missing required vs preferred evidence, controlled alias normalization (`Java` vs `JavaScript` strictly separated), and transparent improvement priorities.
- **Companies:** Personal application history aggregated by company with search, sorting, pagination, and expandable drill-down (never fabricates external hiring rates/reputation/salaries).
- **Insights:** Deterministic rule-based recommendations with explicit evidence, time period, sample size, and internal navigation.

## Security & Privacy
- Every endpoint derives `userId` exclusively from `@AuthenticationPrincipal CustomUserDetails`.
- Zero client-supplied `userId` parameters.
- Zero external AI/LLM calls and zero fabricated production metrics.
- Frontend isolates section state and resets all cached analytics on user switch (`useAuth().user?.id`).
