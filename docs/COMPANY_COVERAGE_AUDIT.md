# Company Coverage Audit — JobPilot AI (Live Read-Only PostgreSQL)

**Audit Timestamp (UTC):** `2026-12-28 15:36:46.700754+00` (`read_only = on`)  
**Flyway Migration:** `V24`  
**Source Script:** `scripts/check-jobpilot-coverage.ps1` → `scripts/jobpilot-coverage.sql`

## Company Registry Coverage
| Metric | Actual Count |
|---|---|
| Registered companies | `14` |
| Active companies | `10` |
| Candidate-visible companies (`active = true AND VERIFIED`) | `10` (**`2.00%`** of 500 target) |
| Pending verification | `4` |
| Rejected | `0` |
| Verified careers URL records | `5` |
| Visible companies without active source link | `4` |
| Visible companies with active jobs | `1` |
| Visible companies without active jobs | `9` |

## Provider & Job Source Coverage
| Platform | Sources | Enabled | Attempted | Recorded Success | Ever Collected | Collected (7d) | Failed (7d) | Last Nonempty Run (UTC) |
|---|---|---|---|---|---|---|---|---|
| `ASHBY` | `4` | `4` | `0` | `0` | `0` | `0` | `0` | — |
| `GREENHOUSE` | `2` | `2` | `1` | `1` | `1` | `1` | `0` | `2026-12-24 14:34:53.003808+00` |
| **`ALL`** | **`6`** | **`6`** | **`1`** | **`1`** | **`1`** | **`1`** | **`0`** | **`2026-12-24 14:34:53.003808+00`** |

## Canonical Job Inventory
| Metric | Actual Count |
|---|---|
| Total canonical jobs | `8` (`ACTIVE = 8`, `EXPIRED = 0`, `CLOSED = 0`, `active_past_deadline = 0`) |
| Discovered in last 24h | `0` |
| Discovered in last 7d | `8` |
| Discovered in last 30d | `8` |
| Latest discovery (UTC) | `2026-12-24 14:34:51.049079+00` |
| Breakdown | `INTERNSHIP` (`2`, `UNSPECIFIED` work mode, unknown min exp), `UNKNOWN` (`6`, `UNSPECIFIED` work mode, unknown min exp) |

## Matching, Notifications & Duplicate Safety
| Metric | Actual Count |
|---|---|
| Current matches | `0` |
| Qualified matches | `0` |
| Linked alerts / emails | `0` / `0` |
| Explained with provider acceptance | `0` |
| Duplicate alert pairs | `0` |
| Multiple email rows pairs | `0` |
| Repeated sent pairs | `0` |
