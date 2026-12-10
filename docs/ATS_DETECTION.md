# ATS Detection Engine — PlacementPilot AI

## 1. Architecture
Package: `com.placementpilot.backend.discovery.ats`
- `AtsDetectionService`: Runs `CareersUrlVerificationService` and evaluates all registered `AtsDetectionRule` beans.
- `StandardAtsRules`: Extensible provider-specific rules matching official ATS domains, board/tenant URL structures, and response markers.

## 2. Supported Providers
| Provider | Enum | Typical Domain / Tenant Pattern |
| --- | --- | --- |
| Greenhouse | `GREENHOUSE` | `boards.greenhouse.io/<tenant>`, `boards-api.greenhouse.io/v1/boards/<tenant>` |
| Lever | `LEVER` | `jobs.lever.co/<slug>`, `api.lever.co/v0/postings/<slug>` |
| Ashby | `ASHBY` | `jobs.ashbyhq.com/<board>`, `api.ashbyhq.com/posting-api/job-board/<board>` |
| Workday | `WORKDAY` | `<tenant>.wd<n>.myworkdayjobs.com` |
| SmartRecruiters | `SMARTRECRUITERS` | `jobs.smartrecruiters.com/<company>` |
| iCIMS | `ICIMS` | `<tenant>.icims.com` |
| Workable | `WORKABLE` | `apply.workable.com/<company>` |
| Taleo | `TALEO` | `<tenant>.taleo.net` |
| Custom | `CUSTOM` | Verified non-ATS careers page |
| Unknown | `UNKNOWN` | Unverified, conflicting, or unrecognized portal |

## 3. Confidence & Conflict Policy
- **HIGH (`>= 80`)**: Multiple independent signals (e.g., official ATS domain + board tenant path + payload reference).
- **MEDIUM (`50–79`)**: Single reliable provider-specific signal or verified non-ATS `CUSTOM` careers page.
- **LOW (`< 50`)**: Weak/ambiguous signal or conflicting signals across multiple providers. Low-confidence results are **never** marked `VERIFIED`; they transition to `REQUIRES_MANUAL_REVIEW`.

## 4. Known Limitations
- JavaScript-heavy SPAs that inject ATS iframes dynamically at runtime without static links or redirects will classify as `CUSTOM` or `UNKNOWN` until headless/JS-aware inspection is added in a later phase.
- Protected or rate-limited portals (`401`/`403`/`429`) are recorded as `BLOCKED` and never bypassed.
