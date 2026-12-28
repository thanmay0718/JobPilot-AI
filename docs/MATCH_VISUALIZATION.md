# Match Visualization — JobPilot AI

## Principles
- **Exact Backend Scores:** Display real backend `matchScore` values (e.g., `94.5%` / `Strong match`) via `MatchRing`. Never round misleadingly or fabricate scores.
- **Separation of Concerns:** Keep distinct indicators for:
  - **Match Score** (weighted over known factors only)
  - **Confidence Level** (`HIGH`, `MEDIUM`, `LOW` with text labels — never color-only)
  - **Data Completeness** (percentage of required job/candidate fields available)
  - **Qualification Status** (`QUALIFIED` vs non-qualified)
- **Unknown vs Zero:** Missing factor scores render as `Unknown` with an empty bar, never `0%`.
- **Accessibility & Motion:** Respects `prefers-reduced-motion`, disables pointer tilt on touch devices, keeps `TiltCard` subtle (`≤ 3°`), uses keyboard-accessible cards (`role="button"`, `Enter`/`Space`), and supports `Escape` dismissal for the details panel.
