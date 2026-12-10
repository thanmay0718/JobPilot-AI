# Job Source Registry — PlacementPilot AI

## 1. Company Source vs. Job Source
- **`CompanySource` (`company_sources`)**: Represents where a specific company's hiring channel lives (e.g., `https://boards.greenhouse.io/example`), its verification state, and ATS detection evidence. One company may have multiple sources.
- **`JobSource` (`job_sources`)**: Represents how PlacementPilot AI retrieves postings from a channel (e.g., `GREENHOUSE_PUBLIC_BOARD_API`), optionally linked to a `company_source_id`, with scheduling metadata (`discovery_priority`, `rate_limit_per_minute`, `concurrency_limit`, `backoff_seconds`).

## 2. Scheduling Foundation (Task 1.6)
- `DiscoverySchedulingProperties` (`app.discovery.scheduling.*`) provides configurable default rate limits, backoff seconds, and per-provider concurrency limits.
- `SourceHealthService.isEligibleForScheduling(JobSource, Instant)` skips disabled sources (`is_active = false` or `health_status = DISABLED`) and enforces exponential backoff (`backoff_seconds * 2^(consecutiveFailures - 1)`, capped at `2^5`).
- Actual provider adapters and periodic polling loops are deferred to **Task 1.7**.
- Credentials must **never** be stored in plain text or inside `source_metadata`.
