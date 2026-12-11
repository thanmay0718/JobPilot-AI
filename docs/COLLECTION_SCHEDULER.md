# Collection Scheduler & Rate Limiting — PlacementPilot AI

## 1. Configuration (`app.discovery.collection.*`)
| Property | Default | Description |
| --- | --- | --- |
| `scheduler-enabled` | `false` | Master switch for periodic `@Scheduled` collection and expiration sweeps |
| `poll-interval-ms` | `300000` | Delay between scheduled collection cycles (5 minutes) |
| `expiration-interval-ms` | `3600000` | Delay between 72-hour stale-job expiration sweeps (1 hour) |
| `max-response-bytes` | `10485760` | 10 MB response cap per HTTP request |
| `max-retries` | `2` | Bounded retries for transient `TIMEOUT`, `NETWORK_ERROR`, `HTTP_5XX` |
| `retry-base-delay-ms` | `1000` | Exponential backoff base delay with jitter |
| `worker-pool-size` | `4` | Bounded executor pool size for manual async collection |
| `allowed-platforms` | `GREENHOUSE,LEVER,ASHBY` | Staged platform rollout filter |

## 2. Rate Limiting & Backoff
- `ProviderRateLimiter` enforces minimum request intervals derived from `job_sources.rate_limit_per_minute`.
- HTTP `429 RATE_LIMITED` is **never retried** in-loop; it is recorded via `SourceHealthService.recordJobSourceFailure`, triggering exponential backoff (`backoff_seconds * 2^(failures-1)`, capped at `32x`).
- Overlapping runs for the same `JobSource` are prevented via `activeSourceIds` in `JobCollectionOrchestrator`.
- Graceful shutdown awaits worker completion up to 10 seconds via `@PreDestroy`.
