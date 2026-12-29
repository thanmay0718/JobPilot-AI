# Company URL & Data Security — JobPilot AI

Hardened in **Task 1.17.10.1** (`CandidateCompanyService.java` + `CompaniesPage.tsx`).

## Rules Enforced
- **Verified careers URL only:** `CandidateCompanyService.resolveVerifiedCareersUrl(Company)` returns `careersUrl` **exclusively** when `careersVerificationStatus == CareersVerificationStatus.VERIFIED`. Pending, unverified, redirected, blocked, or unavailable URLs return `null` (no fallback to `c.getCareersUrl()`).
- **External URL sanitization:** `sanitizeExternalUrl(String)` allows only `http`/`https` schemes with a non-blank host and **rejects embedded credentials** (`user:pass@host`).
- **UI honesty:** When `careersUrl` is `null`, `CompaniesPage.tsx` displays `"Official careers page verification pending"` instead of rendering a clickable unverified link.
- **Strict ownership & visibility:** Only `active = true AND verificationStatus = VERIFIED` companies are returned to candidates; `PENDING_VERIFICATION`, `REJECTED`, and `active = false` return `404`. Personal history and match evidence are derived strictly from `@AuthenticationPrincipal CustomUserDetails`.
- **Internal fields withheld:** `discoveryPriority`, `sourceProvenance`, `manualOverride`, and `careersCheckNotes` are never serialized in candidate DTOs.
