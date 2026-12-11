# Job Collection Architecture — PlacementPilot AI

## 1. Overview
The Task 1.7 Job Collection Engine extends the existing Spring Boot backend (`com.placementpilot.backend.job.collection`) with a modular, rate-limited, SSRF-safe pipeline that fetches public job postings from verified ATS boards, preserves raw provider payloads, normalizes postings, deduplicates across sources, and manages canonical job lifecycles.

## 2. Package Boundaries
- `job/collection/adapter/`: `JobSourceAdapter` contract, `AdapterRegistry`, `AdapterContext`, `AdapterResult`, `AdapterSupport`, and provider implementations (`greenhouse/`, `lever/`, `ashby/`).
- `job/collection/http/`: `ProviderHttpClient` seam and `JdkPinnedProviderHttpClient` (DNS-pinned, SSRF-safe, bounded response reads up to 10 MB, connect/read timeouts).
- `job/collection/ingestion/`: `RawJobPayload` and `JobIngestionService` (persists verbatim raw JSON in `job_source_records`).
- `job/collection/normalization/`: `JobNormalizationService`, `NormalizedJob`, `NormalizedLocation`, `JobLocationParser`, `DescriptionSanitizer`, `RoleCategoryClassifier`.
- `job/collection/deduplication/`: `JobFingerprintService`, `JobDeduplicationService`, `DedupResolution`.
- `job/collection/lifecycle/`: `JobLifecycleService` (controlled 72-hour expiration sweep).
- `job/collection/scheduler/`: `JobCollectionProperties`, `JobCollectionConfig`, `JobDiscoveryScheduler`.
- `job/collection/`: `JobCollectionService` (per-item `REQUIRES_NEW` persistence), `JobCollectionRunService` (run audit), `JobCollectionOrchestrator` (overlap protection, bounded retries, health updates), `ProviderRateLimiter`.

## 3. Transaction & Concurrency Boundaries
- **No DB transactions during network I/O**: `JobCollectionOrchestrator` loads a detached `SourceSnapshot` in a short read transaction, executes `adapter.collect(context)` outside any transaction, and then persists each item in its own short `REQUIRES_NEW` transaction in `JobCollectionService`.
- **Per-source overlap protection**: `JobCollectionOrchestrator` tracks `activeSourceIds` in a `ConcurrentHashMap.newKeySet()` so two runs never execute concurrently for the same `JobSource`.
- **Health isolation**: All source health updates route through `SourceHealthService.recordJobSourceSuccess` and `SourceHealthService.recordJobSourceFailure`.
