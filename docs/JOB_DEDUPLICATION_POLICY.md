# Job Deduplication Policy — PlacementPilot AI

Implemented in `JobDeduplicationService` and `JobFingerprintService` (ADR-008).

## 1. Matching Levels
1. **Level 1 — Exact External Identity**: `(job_source_id, external_job_id)` on `job_source_records`.
   - If the canonical `Job` is `ACTIVE` → `SAME_SOURCE_OBSERVATION`.
   - If the canonical `Job` is `EXPIRED` or `CLOSED` → `REPOSTED_JOB`.
2. **Level 2 — Canonical URL Identity**: SHA-256 of the normalized URL (`canonical_url_hash`, tracking parameters like `utm_*`, `gh_src`, `gh_jid`, `ref`, `source` stripped).
   - Matches existing canonical job → `EXISTING_JOB_UPDATED` (or `REPOSTED_JOB` if previously expired/closed).
3. **Level 3 — Company Fingerprint**: SHA-256 of `(company_id, normalized_title, role_category)` refined by location overlap and employment type compatibility.
   - Confirmed location overlap + compatible employment type → `EXISTING_JOB_UPDATED`.
   - Same company + fingerprint but different location → creates separate canonical `Job` and flags `POSSIBLE_DUPLICATE` with evidence (never silently merges).
   - Same company + fingerprint but missing location on new observation → creates separate canonical `Job` and flags `MANUAL_REVIEW_REQUIRED`.
   - Different companies → never merged (`NEW_JOB`).

## 2. Reposting Policy
- When a previously `EXPIRED` or `CLOSED` job is observed again in a successful collection run:
  - `Job.recordSuccessfulObservation(Instant)` restores `status = ACTIVE`, clears `expiredAt`, increments `repostCount`, and updates `lastRepostedAt`.
  - Historical `job_source_records` and `applications` are preserved intact.
