# Analytics Metrics & Formulas — JobPilot AI

Preserves **ADR-026** definitions across `ApplicationStatisticsService` and `CareerAnalyticsService`.

| Metric | Formula / Population Basis | Zero-Denominator Behavior |
|---|---|---|
| Total Submitted | Applications where `applied_at IS NOT NULL` | Returns `0` |
| Shortlist Rate | Distinct submitted apps with explicit `SHORTLISTED` event ÷ Total Submitted × 100 | API returns `0.00` with `denominator = 0`; UI shows `—` / `Insufficient data (0 submitted)` |
| Interview Rate | Distinct submitted apps with explicit `INTERVIEW` event ÷ Total Submitted × 100 | Same as above |
| Offer Rate | Distinct submitted apps with explicit `OFFER` / `OFFER_ACCEPTED` / `OFFER_DECLINED` event ÷ Total Submitted × 100 | Same as above |
| Offer Acceptance Rate | `OFFER_ACCEPTED` ÷ (`OFFER_ACCEPTED` + `OFFER_DECLINED`) × 100 (`OFFER` undecided excluded) | API returns `0.00` |
| Average Match Score | Average of non-null `applications.snapshot_match_score` for submitted apps | Excludes `NULL`; **preserves valid `0.00%`** |
| Required Skill Coverage | Matched required skill mentions ÷ total required skill mentions across latest deduplicated canonical jobs | Returns `0.00` with `totalRequiredMentions = 0` |
| Skill Priority Score | `(missingRequired × 3.0) + (missingPreferred × 1.0) + (distinctCompanies × 1.5)` | Ranked deterministically |

## Non-Inference Rules
- Skipped stages are **never** inferred: a direct offer without a prior `INTERVIEW` event does **not** increment Interview Rate or Shortlist Rate.
- Completing an interview round does **not** imply passing; only explicit `PASSED`/`FAILED` round statuses classify outcomes.
- Previous-period comparison displays `"Insufficient comparison data"` whenever previous-period denominator is `0` or `range=all_time`.
