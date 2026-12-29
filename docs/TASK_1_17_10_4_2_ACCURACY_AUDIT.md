# Task 1.17.10.4.2 — Matching Accuracy, Funnel Reconciliation & Eligibility Audit

## Stage B — Complete Mathematical Funnel Reconciliation (`268` Active Jobs)
- **Active canonical jobs:** `268`
- **Excluded by location (`NOT Hyderabad AND NOT Remote`):** `197`
- **Excluded by mandatory experience (`>= 1.0 yr` for `FRESHER`):** `3` (`Recruiting Coordinator`, `Business Development Manager, Morocco`, `SDR - Singapore`)
- **Eligible jobs evaluated (100% of eligible pool):** `68` (`50` at `11:46`, `18` at `11:48`, `1` re-scored at `11:55`)
  - `QUALIFIED` (prior to Task 1.17.10.4.2 role/boilerplate guards): `56`
  - `INSUFFICIENT_DATA`: `11`
  - `BELOW_THRESHOLD`: `1` (`56.86%`)
- **Check sum:** `197 + 3 + 68 = 268` exact (`0` skipped by failures, `0` awaiting evaluation).

## Stage C / D / E / F — Root Causes Fixed (Zero Migrations Modified)
1. **Role Classification (`RoleClassificationService.java`):** Zero-migration classifier covering 16 engineering types, 5 technical customer-facing types, engineering management, 14 non-engineering types, and `UNKNOWN` (never defaults unknown titles to `SOFTWARE_ENGINEER`). Proposed forward-only `V25` migration for DB `role_category` persistence awaits user approval.
2. **Fresher Eligibility (`CandidateEligibilityEvaluator.java`):** Explicit `ELIGIBLE` / `POTENTIALLY_ELIGIBLE` / `INELIGIBLE` / `INSUFFICIENT_DATA` distinguishing mandatory vs preferred experience, graduation year, seniority/leadership titles, and non-engineering roles.
3. **Qualification Guards (`MatchQualityEvaluator.java`):** Blocks non-engineering, engineering management, and senior/founding customer-facing roles from becoming `QUALIFIED` even with `100%` skill overlap.
4. **Identical `89.21%` Explained:** Exact math `(55×83.33 + 20×100 + 10×100)/85 = 89.21%`; root cause was Glean `GitHub` boilerplate (removed) + legacy `RoleCategoryClassifier` default (guarded).
5. **54 Jobs Without Skills Audited:** `46` genuinely non-technical, `7` Pass-1-only openings (`< 72h`), `1` technical title with no matched token (`SDE 3, GRC`).
6. **268 vs 261 Freshness Reconciled:** Exact 7 external IDs identified (5 `ASHBY_COMMURE`, 2 `ASHBY_SARVAM`), all `ACTIVE` within 72h.
7. **Matching Quality Benchmark (`MatchingQualityBenchmarkTest.java`):** 38 role titles + 8 eligibility scenarios + 5 qualification checks + boilerplate/alias extraction checks.

## Safety & Isolation
- Live services healthy & authenticated (`PostgreSQL :5432`, `AI :8000 HTTP 200`, `API :8080`, `UI :5173`).
- `notifications = 0`, `delivery_logs = 0`, `other_user_matches = 0`, `duplicate_current_matches = 0`.
- Reclassification/rematching of existing 68 live DB rows is ready to run upon user approval (no unapproved destructive SQL executed).
- No `V1`–`V24` migrations modified, no `.env` changes, no emails sent, no commits/pushes.
