# Company Registry & Seed Importer — PlacementPilot AI

## 1. Overview
The Company Registry (`companies`, `company_sources`, `company_tags`) stores target employers (initial target: 500 Indian tech employers) and their career channels.

## 2. Deduplication & Provenance Rules
- **Unique Identifiers**: `slug` (kebab-case), `normalized_domain` (lowercase domain without `www.`), and `normalized_name` (trimmed lowercase single-spaced name).
- **Soft Deactivation**: Companies are deactivated (`is_active = false`) rather than deleted to preserve job and application referential integrity.
- **Manual Override Protection**: Admin edits set `manual_override = true` (`source_provenance = 'ADMIN_MANUAL'`). Subsequent CSV seed imports will **not** overwrite manually overridden or `VERIFIED` company fields.

## 3. CSV Seed Importer (`CompanySeedImporterService`)
- **Schema**: Strictly validates the 16-column RFC 4180 CSV header defined in [COMPANY_SEED_SPECIFICATION.md](file:///c:/Users/bunny/JobPilot-AI/docs/COMPANY_SEED_SPECIFICATION.md).
- **Modes**:
  - Preview (`POST /api/v1/admin/companies/import/preview`, `dryRun=true`): validates headers/rows, counts duplicates/missing URLs, and returns `CompanyImportSummaryResponse` without writing to PostgreSQL.
  - Live Import (`POST /api/v1/admin/companies/import`, `dryRun=false`): idempotently inserts new companies and updates non-overridden companies, persists `SUPPORTED_ROLE` tags and `CompanySource` provenance, and reports invalid rows in `rowErrors` without silently discarding them.

## 4. Safe Careers URL Verification (`CareersUrlVerificationService`)
- Enforces `http`/`https` schemes, blocks credentials in URLs, resolves DNS, and rejects loopback, private (`10/8`, `172.16/12`, `192.168/16`), CGNAT (`100.64/10`), IPv6 ULA (`fc00::/7`), and cloud metadata (`169.254.169.254`) targets.
- Follows up to 5 redirects manually, re-validating every redirect target against the SSRF policy.
- Enforces connect (5s) and read (8s) timeouts, caps response size at 512 KB, and never executes JavaScript.
- Distinguishes `VERIFIED`, `REDIRECTED`, `UNAVAILABLE`, `BLOCKED`, `REQUIRES_MANUAL_REVIEW`, and `NOT_CHECKED`. Never overwrites a previously `VERIFIED` official URL with an unverified result.
