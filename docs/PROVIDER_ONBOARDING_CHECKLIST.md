# Provider Onboarding Checklist — PlacementPilot AI

Use this checklist before enabling any new provider or live company source.

- [ ] Official documentation reviewed and access method authorized (no CAPTCHA/login bypass or unauthorized scraping).
- [ ] Terms of service, rate limits, attribution rules, and redistribution restrictions confirmed.
- [ ] Credentials (if required) supplied via environment variables only — zero secrets in Git, docs, or logs.
- [ ] Adapter implements `JobSourceAdapter` with accurate `ProviderCategory` and `requiresCompanyTenant()`.
- [ ] Adapter respects `context.acquireRequestPermission()`, `maxResponseBytes`, `maxPagesPerRun`, and `maxJobsPerRun`.
- [ ] Partial pagination failures return `AdapterResult.failure(...)` (never truncate/expire active jobs).
- [ ] Missing optional fields remain `null` (zero fabrication).
- [ ] Provider defaults to `enabled=false` in configuration.
- [ ] Offline contract tests pass (`empty`, `429`, `5xx`, timeout, oversized, unsafe URL, missing tenant).
- [ ] Cross-source deduplication verified against existing canonical jobs.
