# Real Job Source Verification — JobPilot AI

Audited against PostgreSQL (`V24`) and verified live public ATS feeds on **`2026-12-28`**.

| Provider | Sources Configured | Enabled | Public Feed Probe | Recorded DB Success | Active DB Jobs | Readiness |
|---|---|---|---|---|---|---|
| `GREENHOUSE` | `2` (`groww`, `gleanwork`) | `2` | **`HTTP 200` (`8` + `111` = `119` live)** | `1` (`groww`, `2026-12-24`) | `8` | `LIVE VERIFIED` (both feeds reachable) |
| `ASHBY` | `4` (`aiprise`, `Commure`, `headout`, `sarvam`) | `4` | **`HTTP 200` (`16` + `64` + `15` + `50` = `145` live)** | `0` | `0` | `LIVE VERIFIED` (all 4 feeds reachable) |
| `LEVER` | `0` | `0` | — | `0` | `0` | `NOT CONFIGURED` (adapter ready) |

> Total live public openings verified across all 6 configured sources: **`264`**. Ingestion into PostgreSQL occurs when `.\scripts\start-jobpilot.ps1 -DiscoveryOnly` runs the scheduled collector against the stopped/restarted backend.
