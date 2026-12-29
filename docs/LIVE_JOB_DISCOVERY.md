# Live Job Discovery — JobPilot AI

Updated in **Task 1.17.10.3**.

## Six-Source Live Public ATS Probe (`2026-12-28`)
| Company | Provider | Tenant / Board | HTTP Status | Public Openings |
|---|---|---|---|---|
| Groww | `GREENHOUSE` | `groww` | `HTTP 200` | `8` |
| Glean | `GREENHOUSE` | `gleanwork` | `HTTP 200` | `111` |
| AiPrise | `ASHBY` | `aiprise` | `HTTP 200` | `16` |
| Commure | `ASHBY` | `Commure` | `HTTP 200` | `64` |
| Headout | `ASHBY` | `headout` | `HTTP 200` | `15` |
| Sarvam AI | `ASHBY` | `sarvam` | `HTTP 200` | `50` |
| **Total** | — | **`6` sources** | **All `200`** | **`264`** |

## Defect Caught & Fixed
- **Substring false positive (`"internal"` matching `"intern"`):**
  - Live PostgreSQL rows `Assistant Manager - Internal Audit` and `Senior Associate - Internal Audit` at Groww were misclassified as `INTERNSHIP` / `SOFTWARE_ENGINEERING_INTERN`.
  - Fixed in `JobNormalizationService.java`, `RoleCategoryClassifier.java`, `GreenhouseJobAdapter.java`, and `LeverJobAdapter.java` using word-boundary regex `\bintern(ship|s)?\b`.
  - Covered by `JobClassificationWordBoundaryTest`.
