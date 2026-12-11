# Provider Adapters — PlacementPilot AI

> Verified against official provider documentation on **2026-12-11**.

## 1. Common Adapter Contract (`JobSourceAdapter`)
Every adapter implements:
- `AtsPlatform platform()`
- `boolean supports(JobSource source)`
- `AdapterResult collect(AdapterContext context)`

Adapters never infer or fabricate tenant identifiers from company names. `AdapterRegistry.buildContext` requires a linked `CompanySource` with a non-blank `ats_tenant_identifier`.

## 2. Greenhouse (`GreenhouseJobAdapter`)
- **Official reference**: `https://developers.greenhouse.io/job-board.html`
- **Verified endpoint**: `GET https://boards-api.greenhouse.io/v1/boards/{board_token}/jobs?content=true`
- **Pagination**: Single unpaginated response returning `{ "jobs": [...] }`.
- **Extracted fields**: `id`, `title`, `content` (HTML, entity-decoded then sanitized during normalization), `location.name`, `offices[].name`, `departments[].name`, `metadata[]` (employment type hint), `absolute_url`.
- **Limitation**: `first_published` is only exposed on the per-job retrieve endpoint; `publishedAt` is left `null` unless `first_published` is present (never fabricated from `updated_at`).

## 3. Lever (`LeverJobAdapter`)
- **Official reference**: `https://github.com/lever/postings-api`
- **Verified endpoint**: `GET https://api.lever.co/v0/postings/{site}?mode=json&skip={skip}&limit=100`
- **Pagination**: Offset pagination via `skip` and `limit` (page size `100`, safety cap `50` pages). If HTTP 429 or an error occurs mid-pagination, the entire fetch returns failure so partial pages never look like a complete listing.
- **Extracted fields**: `id`, `text` (title), `description`/`descriptionPlain`, `categories.{location, commitment, team, department}`, `workplaceType`, `hostedUrl`, `applyUrl`, optional `createdAt` (epoch millis).

## 4. Ashby (`AshbyJobAdapter`)
- **Official reference**: `https://developers.ashbyhq.com/docs/public-job-posting-api`
- **Verified endpoint**: `GET https://api.ashbyhq.com/posting-api/job-board/{JOB_BOARD_NAME}`
- **Pagination**: Single unpaginated public response returning `{ "jobs": [...] }`. No private/authenticated endpoints are used.
- **Extracted fields**: `id` (falls back to `jobUrl` path segment when absent), `title`, `location`, `secondaryLocations[].location`, `department`, `team`, `workplaceType`, `employmentType`, `descriptionHtml`/`descriptionPlain`, `publishedAt`, `jobUrl`, `applyUrl`.
