# Pilot Companies Seed Evidence (`pilot_companies_india.csv`)

Verification Date: `2026-12-24`  
Policy: Per `docs/COMPANY_SEED_SPECIFICATION.md` Section 4 (Zero Fabrication Rule), a company is marked `VERIFIED` only when its official domain/careers page directly links to or embeds the exact ATS platform and tenant identifier. Entries returning HTTP 403 or JS-rendered pages without an observed tenant link in static HTML/JS are marked `PENDING_VERIFICATION` with `ats_platform=unknown`, blank `ats_tenant_identifier`, and `is_active=false`.

| `company_id` | Status | Official Careers Page Checked | Observed Evidence | `last_verified_at` |
| --- | --- | --- | --- | --- |
| `groww` | `VERIFIED` | `https://groww.in/careers` (HTTP 200) | Directly links to `https://job-boards.eu.greenhouse.io/groww` (`greenhouse`, tenant `groww`) | `2026-12-24` |
| `glean` | `VERIFIED` | `https://www.glean.com/careers` (HTTP 200) | Inline script sets Greenhouse company token `gleanwork` and fetches `https://boards-api.greenhouse.io/v1/boards/${company}/jobs?content=true` | `2026-12-24` |
| `meesho` | `VERIFIED` | `https://meesho.io/jobs` (HTTP 200) | Next.js chunk `/_next/static/chunks/pages/jobs-721b32edb85df57d.js` fetches `https://api.lever.co/v0/postings/meesho` (`lever`, tenant `meesho`) | `2026-12-24` |
| `cred` | `VERIFIED` | `https://cred.club` -> `https://careers.cred.club/openings` (HTTP 200) | SSR payload embeds `https://jobs.lever.co/cred/...` job URLs (`lever`, tenant `cred`) | `2026-12-24` |
| `floqast` | `VERIFIED` | `https://www.floqast.com/careers` (HTTP 200) | Inline script configures `accountName: "floqast"` and fetches `https://api.lever.co/v0/postings/${options.accountName}` (`lever`, tenant `floqast`) | `2026-12-24` |
| `entrata` | `VERIFIED` | `https://www.entrata.com/careers` (HTTP 200) | Directly links to `https://jobs.lever.co/entrata` (`lever`, tenant `entrata`) | `2026-12-24` |
| `headout` | `VERIFIED` | `https://www.headout.com/careers/` (HTTP 200) | Next.js chunk `73256-fe3969b23f0183f6.js` links to `https://jobs.ashbyhq.com/headout` (`ashby`, tenant `headout`) | `2026-12-24` |
| `aiprise` | `VERIFIED` | `https://www.aiprise.com/careers` (HTTP 200) | Directly links to `https://jobs.ashbyhq.com/aiprise` (`ashby`, tenant `aiprise`) | `2026-12-24` |
| `commure` | `VERIFIED` | `https://www.commure.com/careers` (HTTP 200) | Directly embeds `https://jobs.ashbyhq.com/Commure/embed?version=2` (`ashby`, tenant `Commure`) | `2026-12-24` |
| `sarvam` | `VERIFIED` | `https://www.sarvam.ai/careers` (HTTP 200) | SSR payload embeds `https://jobs.ashbyhq.com/sarvam/...` application URLs (`ashby`, tenant `sarvam`) | `2026-12-24` |
| `rubrik` | `PENDING_VERIFICATION` | `https://www.rubrik.com/company/careers` (HTTP 403) | Blocked by WAF/HTTP 403; official ATS tenant linkage could not be directly verified | *(blank)* |
| `stripe` | `PENDING_VERIFICATION` | `https://stripe.com/in/careers/search` (HTTP 200) | SSR payload includes `greenhouseId` fields, but no direct `boards.greenhouse.io/stripe` link or board token was exposed | *(blank)* |
| `databricks` | `PENDING_VERIFICATION` | `https://www.databricks.com/company/careers/open-positions` (HTTP 200) | Gatsby JS-rendered page; no direct Greenhouse board link or token observed in static HTML/JS | *(blank)* |
| `atlan` | `PENDING_VERIFICATION` | `https://atlan.com/careers/` (HTTP 200) | CSP allows `https://*.ashbyhq.com`, but no exact `jobs.ashbyhq.com/atlan` tenant link was observed in static HTML/JS | *(blank)* |
