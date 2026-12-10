# Company Seed Specification — PlacementPilot AI

This document defines the curation strategy, CSV data schema, source verification policy, and ATS metadata model for PlacementPilot AI's initial registry of **500 companies** hiring in the Indian technology job market.

> [!NOTE]
> This specification governs **Phase 0 / Task 0.3** and feeds directly into **Phase 3 (Company Discovery Engine)**, **Phase 4 (ATS Detection Engine)**, and **Phase 5 (Job Collection Engine)**. It does not duplicate the system architecture or roadmap.

---

## 1. Company Coverage Strategy

### 1.1 Target Sectors
To represent the breadth of engineering opportunities in India, the 500-company registry will cover seven employer categories:

1. **Large Product-Based Technology Companies** (global tech MNCs with Indian engineering centers / GCCs and large Indian product leaders)
2. **IT Services and Consulting** (enterprise engineering, digital transformation, and campus-hiring majors)
3. **Startups and Scale-Ups** (Series A+ growth-stage startups and unicorns with active engineering teams)
4. **Fintech and Financial Services** (payments, lending, wealth-tech, banking technology centers)
5. **E-Commerce and Consumer Technology** (marketplaces, quick-commerce, logistics-tech, mobility, media/consumer apps)
6. **SaaS and Enterprise Software** (B2B SaaS, developer tools, cloud infrastructure, cybersecurity)
7. **Other Relevant Technology Employers** (edtech, healthtech, semiconductor/embedded software, industrial/automotive R&D centers)

### 1.2 Avoiding Arbitrary Quotas & Sector Concentration
- **No rigid fixed quotas**: Rather than forcing arbitrary equal counts (which distort real hiring volume), curation uses **diversity guardrails** anchored to active Indian engineering hiring demand.
- **Concentration cap**: No single sector may exceed **25% (125 companies)** of the 500-company registry.
- **Minimum floor**: Every listed sector must maintain a meaningful presence (at least **5% / 25 companies**) so candidates targeting different career paths—such as campus GET drives in IT services vs. SDE roles in product/SaaS startups—are all well served.
- **Geographic & Size Diversity**: Selection balances major Indian tech hubs (Bengaluru, Hyderabad, Pune, NCR, Chennai, Mumbai, and remote-India) and spans `STARTUP`, `MID_SIZE`, `LARGE`, and `ENTERPRISE` organizations.

---

## 2. Target Role Relevance

Every candidate company included in the registry must demonstrably hire in India for one or more of the five agreed role categories:

1. **`SDE / Software Engineer`** — Core software development roles (new grad to mid-level).
2. **`Java Backend Developer`** — Backend engineering roles centered on Java/Spring/distributed systems (common across fintech, e-commerce, enterprise SaaS, and GCCs).
3. **`Full Stack Developer`** — End-to-end web/application engineering roles (heavily represented in startups, scale-ups, and SaaS).
4. **`Software Engineering Intern`** — Summer/winter internships and pre-placement offer (PPO) pipelines.
5. **`Graduate Engineer Trainee`** — Structured campus and off-campus fresher hiring programs (common across IT services, consulting, and large engineering enterprises).

**Prioritization Criteria**:
- Companies hiring across **multiple** target roles (e.g., both `SDE / Software Engineer` and `Software Engineering Intern`) are prioritized.
- Companies with no verifiable India engineering presence or exclusively non-software hiring are excluded.

---

## 3. Company Registry Data Format (CSV Schema)

The seed registry will be stored as a **UTF-8, RFC 4180-compliant CSV** file (with LF line endings and a header row). Multi-value fields use a pipe (`|`) delimiter without extra whitespace.

### 3.1 Field Definitions

| # | Field Name | Required | Format / Type | Permitted Values / Rules |
| --- | --- | --- | --- | --- |
| 1 | `company_id` | Yes | String (slug) | Unique lowercase kebab-case identifier (e.g., `flipkart`, `razorpay`, `tcs`) |
| 2 | `company_name` | Yes | String | Official/canonical company display name |
| 3 | `official_website` | Yes | URL (`https://...`) | Canonical root domain URL (used for deduplication) |
| 4 | `careers_url` | Yes* | URL (`https://...`) | Official company careers landing page (*required for `VERIFIED` records) |
| 5 | `country` | Yes | String (ISO-3166-1 alpha-2) | `IN` (India hiring focus) |
| 6 | `headquarters_location` | Yes | String | Primary city/country or India hub (e.g., `Bengaluru, IN`) |
| 7 | `industry` | Yes | Enum | `PRODUCT_TECH`, `IT_SERVICES`, `STARTUP_SCALEUP`, `FINTECH`, `ECOMMERCE_CONSUMER`, `SAAS_ENTERPRISE`, `OTHER_TECH` |
| 8 | `company_size_category` | Yes | Enum | `STARTUP` (<200), `MID_SIZE` (200–999), `LARGE` (1000–9999), `ENTERPRISE` (10000+) |
| 9 | `supported_roles` | Yes | Pipe-delimited Enum(s) | One or more of: `SDE / Software Engineer`, `Java Backend Developer`, `Full Stack Developer`, `Software Engineering Intern`, `Graduate Engineer Trainee` |
| 10 | `ats_platform` | Yes | Enum | `greenhouse`, `lever`, `workday`, `ashby`, `smartrecruiters`, `custom`, `unknown` |
| 11 | `ats_tenant_identifier` | No | String | Exact ATS board/tenant slug or subdomain (leave blank if `custom` or `unknown`; never guessed) |
| 12 | `job_source_type` | Yes | Enum | `ATS_API`, `ATS_BOARD`, `CAREER_PAGE`, `UNKNOWN` |
| 13 | `source_url` | Yes | URL (`https://...`) | Exact URL inspected to verify the company and careers/ATS link |
| 14 | `verification_status` | Yes | Enum | `VERIFIED`, `PENDING_VERIFICATION`, `REJECTED` |
| 15 | `last_verified_at` | Conditional | ISO-8601 Date (`YYYY-MM-DD`) | Required when `verification_status` is `VERIFIED` or `REJECTED`; blank if `PENDING_VERIFICATION` |
| 16 | `is_active` | Yes | Boolean | `true` or `false` (must be `false` when `verification_status` is `REJECTED`) |

---

## 4. Source Verification Policy

1. **Official Sources First**:
   - All `official_website` and `careers_url` values must originate from official company domains, official company social/LinkedIn links to their own site, or directly observed official ATS boards linked from the company's own website.
2. **Zero Fabrication Rule**:
   - Never guess, infer, or construct `careers_url` or `ats_tenant_identifier` values from patterns (e.g., never assume `boards.greenhouse.io/<company>` without observing it). If unverified, set `ats_platform=unknown`, `ats_tenant_identifier=""`, and `verification_status=PENDING_VERIFICATION`.
3. **Verification States**:
   - `VERIFIED`: Official website, active India engineering careers page, and source URL confirmed. Eligible for automated discovery when `is_active=true`.
   - `PENDING_VERIFICATION`: Candidate company identified, awaiting manual/automated confirmation of careers URL or ATS metadata. Excluded from automated job collection.
   - `REJECTED`: Duplicate, defunct, acquired/merged without independent hiring, or no relevant India engineering roles. Must have `is_active=false`.
4. **Source Attribution & Timestamps**:
   - Every record must retain `source_url` and `last_verified_at` so future audits can trace how and when the entry was validated.
5. **Broken, Redirected, and Duplicate Handling**:
   - **Broken URLs** (HTTP 404/410, DNS failure, or repeated 5xx): Flag for re-verification; if unresolved, transition to `PENDING_VERIFICATION` or `REJECTED` with `is_active=false`.
   - **Redirects** (HTTP 301/308): Follow to the final canonical destination. If the redirect resolves to an official careers subdomain or official ATS board, update `careers_url` / `ats_platform` and record the new `last_verified_at`.
   - **Duplicates**: Deduplicate by normalized root domain of `official_website` (and `ats_platform` + `ats_tenant_identifier`). Subsidiaries sharing a parent career portal are consolidated or marked `REJECTED` (duplicate) with `is_active=false`.

---

## 5. ATS and Discovery Metadata

The `ats_platform`, `ats_tenant_identifier`, `job_source_type`, and `source_url` columns bridge the seed registry with **Phase 4 (ATS Detection Engine)** and **Phase 5 (Job Collection Engine)**:

| `ats_platform` | `ats_tenant_identifier` Example / Meaning | Typical `job_source_type` | Discovery / Collection Support |
| --- | --- | --- | --- |
| `greenhouse` | Board token (e.g., `razorpay`) from `boards.greenhouse.io/<token>` | `ATS_API` / `ATS_BOARD` | Collected via Greenhouse public job board API/feed |
| `lever` | Site slug from `jobs.lever.co/<slug>` | `ATS_API` / `ATS_BOARD` | Collected via Lever postings API/board |
| `workday` | Tenant + site path (e.g., `company.wd5.myworkdayjobs.com/<site>`) | `ATS_BOARD` | Collected via Workday job search endpoint/adapter |
| `ashby` | Job board name from `jobs.ashbyhq.com/<board>` | `ATS_API` / `ATS_BOARD` | Collected via Ashby public job board API/feed |
| `smartrecruiters` | Company identifier from `jobs.smartrecruiters.com/<company>` | `ATS_API` / `ATS_BOARD` | Collected via SmartRecruiters postings API |
| `custom` | Blank (or portal identifier if applicable) | `CAREER_PAGE` | Handled by company-specific or generic HTML/JSON career-page extractor |
| `unknown` | Blank | `UNKNOWN` | Queued for Phase 4 ATS Detection Engine inspection |


## 6. Future Company Discovery and Maintenance Workflow

The Phase 3 Company Discovery Engine will maintain the registry through the following workflow:

1. **Discovery:** Identify candidate companies using official company directories, technology employer lists, verified industry sources and company websites.
2. **Validation:** Confirm company identity, official website, Indian engineering presence and relevant target-role hiring.
3. **Enrichment:** Discover official careers URLs, ATS platform, tenant identifier, industry, company size and supported roles.
4. **Deduplication:** Compare normalized official domains, canonical company names and ATS identifiers before creating records.
5. **Verification:** Assign `VERIFIED`, `PENDING_VERIFICATION` or `REJECTED` based on the source verification policy.
6. **Human Review:** Send uncertain records, conflicting sources, subsidiaries and ambiguous ATS detections for manual review.
7. **Maintenance:** Periodically recheck active career URLs and company status. Update verification timestamps and deactivate records that no longer satisfy the criteria.

Only `VERIFIED` and active records may enter automated job discovery.

## 7. Acceptance Criteria

A company can count toward the initial target of 500 verified companies only when:

- Its canonical identity and official website are verified.
- Its official careers page or officially linked ATS board is accessible.
- It has a verifiable Indian engineering hiring presence.
- It supports at least one of the five target role categories.
- Its industry and company-size classifications are populated.
- Its source URL and verification date are recorded.
- Its verification status is `VERIFIED`.
- Its active status is `true`.
- It does not duplicate another company record under the registry's deduplication rules.

### Registry completion criteria

The initial registry is considered complete when:

- It contains 500 unique, verified and active companies.
- All seven industry sectors are represented.
- No sector exceeds 25% of the registry or falls below the 5% minimum.
- All five target role categories are represented across the registry.
- Every company record passes the required-field and source-verification checks.
- No fabricated career URLs or ATS identifiers are present.

The 500-company target is a quality-controlled milestone, not a reason to accept unverified records. If fewer than 500 companies meet the criteria, continue discovery rather than weakening verification standards.