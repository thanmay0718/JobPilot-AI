# Stage A Audit — Task 1.17.3.2 (Email Verification Delivery, Custom Roles & Startup)

**Verdict:** `PASS (OFFLINE/BUILD VERIFIED; LIVE GMAIL OPT-IN PENDING)`  
**Date:** 2026-12-28

## Implemented & Verified
1. **Real verification email delivery pipeline:**
   - Added `VerificationEmailTemplateRenderer` (white-background HTML + plain text, URL fragment `#token=...`, preview at `backend/target/verification-email-preview.html`).
   - Updated `EmailVerificationService` to dispatch via `GmailApiClient` using ephemeral in-memory raw tokens, enforce fail-closed recipient allowlist, skip cooldown/token invalidation when `GMAIL_ENABLED=false`, and return truthful statuses (`DELIVERY_DISABLED`, `DRY_RUN_PREPARED`, `GMAIL_ACCEPTED`, `UNKNOWN_OUTCOME`, `DELIVERY_FAILED`, `ALREADY_VERIFIED`).
   - Added `/verify-email` (`VerifyEmailScreen.tsx`) that strips `#token=...` immediately and requires explicit confirmation click.
2. **Custom role eligibility:** Updated `JobQueryService.findEligibleJobs(...)` and `buildEligibleSpec(...)` so `custom_role_label` matches `normalizedTitle` case-insensitively alongside canonical `roleCategories` (never returning all jobs when only custom roles are configured).
3. **Single-command Windows PowerShell 5.1 launcher:** Added [scripts/start-jobpilot.ps1](file:///c:/Users/bunny/JobPilot-AI/scripts/start-jobpilot.ps1) loading `backend/.env` safely without printing secrets, sharing `AI_SERVICE_API_KEY` between FastAPI (`:8000`) and Spring Boot (`:8080`), keeping Gmail disabled by default, starting Vite (`:5173`), checking `/health` endpoints, and cleaning up started processes on exit.
4. **Tests:** `EmailVerificationServiceIntegrationTest` extended (`DELIVERY_DISABLED` cooldown safety, `DRY_RUN_PREPARED`, digest-only check, single-use/expired/invalid checks, synthetic HTML preview generation).
