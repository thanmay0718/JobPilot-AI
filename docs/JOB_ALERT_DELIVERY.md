# Job Alert Email Delivery — JobPilot AI

Audited in **Task 1.17.10.2** (`EmailTemplateRenderer.java`).

## Existing Template Quality
- Responsive, accessible HTML + plain-text `multipart/alternative` MIME payload.
- RFC 2047 UTF-8 `Subject:` encoding (`encodeHeaderUtf8`).
- Strict HTML escaping, CRLF header-injection sanitization, and `http`/`https` URL validation.
- Displays: JobPilot AI header, match percentage, job title, company, location, work mode, experience requirement, **matched skills**, **missing required skills**, **missing preferred skills**, and safe official job posting button.
- Zero tracking pixels, zero PII leakage, zero fabricated salaries or deadlines.

## Safety Controls
- **Default state:** `GMAIL_ENABLED=false`, `GMAIL_JOB_ALERTS_ENABLED=false`.
- **Fail-closed allowlist:** Requires explicit recipient allowlist configuration.
- **No blind retries on `UNKNOWN_OUTCOME`:** Post-submit timeouts/crashes transition to `UNKNOWN_OUTCOME` and are never automatically resent.
- **Live job-alert send status:** `NOT RUN` (awaiting explicit owner approval for one controlled self-send).
