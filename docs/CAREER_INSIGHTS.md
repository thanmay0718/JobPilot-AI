# Personalized Career Insights — JobPilot AI

Generated deterministically by `CareerAnalyticsService.buildInsightsList(...)` from authenticated candidate records (zero LLM calls, zero fabricated predictions).

## Insight Categories
- **FOLLOW_UP:** Active non-terminal applications with overdue follow-up dates.
- **INTERVIEW:** Upcoming scheduled/rescheduled rounds and past rounds still awaiting status update.
- **CONVERSION:** Exact recorded application-to-interview conversion rate for the selected period with numerator/denominator evidence.
- **SKILL:** Top recurring missing required skill across deduplicated latest job matches.
- **RESUME:** Observed interview-rate difference between resume versions when both have `>= 5` submitted applications (explicitly noted as correlation only).
- **ONBOARDING:** Prompt to start tracking submitted applications when history is empty.

Every insight includes: `title`, `observation`, `evidence`, `timePeriod`, `sampleSize`, `suggestedAction`, and `targetRoute`.
