# Cross-Source Deduplication & Source Authority Policy (Task 1.18.2)

## 1. Deduplication Hierarchy

1. **Exact Source Observation (`job_source_records`)**: `(job_source_id, external_job_id)` — updates `last_seen_at` and provenance without creating duplicate canonical jobs.
2. **Canonical Application URL (`jobs.canonical_url_hash`)**: Lowercased scheme/host, default ports stripped, trailing slash normalized, tracking parameters removed (`utm_*`, `gh_src`, `gh_jid`, `ref`, `ref_src`, `source`, `fbclid`, `gclid`, `trk`, `trackingid`, `icid`, `mc_cid`, `mc_eid`, `li_fat_id`) while meaningful parameters (e.g., `jobId`) are preserved.
3. **Company + Fingerprint (`company_id, dedup_fingerprint`)**: SHA-256 of `(company_id, normalized_title, role_category)` refined by location overlap and employment-type compatibility. Ambiguous matches are **never** silently merged; they remain separate and are flagged `POSSIBLE_DUPLICATE` or `MANUAL_REVIEW_REQUIRED`.

## 2. Source Authority Priority (`SourceAuthorityPolicy`)

Lower numeric priority = higher authority:
1. `COMPANY_CAREER_PORTAL` (`1`) — Verified official company career page
2. `COMPANY_ATS` (`2`) — Verified Greenhouse / Lever / Ashby / ATS feed
3. `AGGREGATOR` (`3`) — Authorized multi-company aggregator API
4. `OTHER` (`4`) — Other approved discovery source

Rules:
- Never overwrite a verified official/ATS application URL with a lower-authority aggregator link.
- Upgrade an aggregator URL when a higher-authority official/ATS URL arrives later.
- Never overwrite non-blank authoritative fields with missing/blank values.
- A job disappearing from one aggregator never expires an opening still active on another authoritative source.

## 3. Downstream Protection
- Existing `job_matches` history is preserved via `is_latest` / `is_stale`.
- Logical `notifications` are keyed on `(userId, jobId[, repostCount])` — never `jobMatchId` — so cross-source duplicate observations never trigger repeat alerts.
- `applications` history remains untouched via `UNIQUE (user_id, job_id)`.
