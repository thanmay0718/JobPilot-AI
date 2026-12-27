# Task 1.17.3.1 Audit — Stabilization, Email Verification, Dynamic Preferences & Resume Recovery

**Status:** `DONE` (automated verification passed; restart running backend on `:8080` to apply `V23`)  
**Date:** 2026-12-27  
**Flyway Migrations:** `V1`–`V23` (`V23` forward-only; `V1`–`V22` untouched)  
**New Dependencies:** None

---

## 1. Root Causes & Implemented Fixes

1. **Dashboard Summary Error & Stale Loading Greeting**
   - *Fixes:* Fixed missing `NoResourceFoundException` 404 mapping in `GlobalExceptionHandler.java` (so unknown paths return `404`, not `500`), replaced the arbitrary 200-record in-memory qualified match count in `DashboardController` with DB-level `JobMatchRepository.countActiveQualifiedLatestMatches(...)`, removed the persistent `"Loading your personalized career workspace…"` greeting on failure, replaced the oversized summary error box with a compact retry card, and never display `0%` when profile completeness failed to load.
2. **Email Verification for Existing Logged-In Users**
   - *Fixes:* Added `V23` table `email_verification_tokens` (SHA-256 digest only, single-use, 24h TTL, 60s cooldown), `EmailVerificationService`, `EmailVerificationController` (`POST /api/v1/auth/email-verification/request`, `POST /api/v1/auth/email-verification/confirm`), `SecurityConfig` permitAll for `/confirm`, and an actionable dashboard banner with masked email (`t*****@gmail.com`) and explicit `DELIVERY_DISABLED` messaging when Gmail is disabled.
3. **Login Security Email Premature Cancellation**
   - *Root cause:* `NotificationOrchestrationService.findCancellationReason(...)` cancelled `LOGIN_SUCCESS:` notifications with `JOB_INACTIVE` because they have no linked `Job`.
   - *Fix:* Added explicit `SYSTEM_ALERT` + `LOGIN_SUCCESS:` bypass requiring only an `ACTIVE` user and verified email. Added regression check inside `LoginSecurityNotificationIntegrationTest`.
4. **Searchable Dynamic Job Roles & Locations**
   - *Fixes:* Extended `preferred_roles` in `V23` (`custom_role_label VARCHAR(120)`, nullable `role_category`, CHECK `chk_preferred_roles_identity`), updated `PreferredRole`, `PreferredRoleDto`, `JobPreferenceService`, and `JobQueryService`. Built `frontend/src/data/catalogs.ts` (33 roles + 27 Indian/remote locations with aliases like `Bangalore ↔ Bengaluru`, `Gurgaon ↔ Gurugram`, `Vizag ↔ Visakhapatnam`) and replaced fixed buttons in `PreferencesStep.tsx` with search-as-you-type chips + custom entry.
5. **Minimum Match Score Control & Threshold Precedence**
   - *Fixes:* Created `MatchScoreSlider.tsx` (`−` / slider / `+` / numeric input, 0–100 integer, zero accidental mouse-wheel increments). Updated `JobMatchingService.resolveUserMinMatchScore(...)` so `JobPreference.minMatchScore` (including `0%`) takes precedence over default `NotificationPreference.minMatchScore`.
6. **Top Match Fallback, Match DTO Mapping & Resume Recovery**
   - *Fixes:* Added `qualifiedOnly=true` to `GET /api/v1/matches`, removed the `?? matches[0]` fallback in `DashboardPage.tsx`, fixed `skills.matchedRequired`/`skills.missingRequired` mapping in `models.ts` & `DashboardPage.tsx`, selected the actual `primary` resume, added an inline `FAILED` resume recovery card with **Retry parsing** and **Replace resume**, and updated `PersonalStep.tsx` to mark Phone number as required to match `ProfileCompletionService`.

## 2. Verification Results
- **Frontend Production Build:** `npm run build` (`tsc --noEmit && vite build`) → **`BUILD SUCCESS`** (`1.08s`, `dist/assets/index-*.css` `32.23 kB` / gzip `6.59 kB`, `dist/assets/index-*.js` `314.64 kB` / gzip `92.93 kB`)
- **AI Service:** `python -m pytest -v` → **`17 passed in 1.62s`**
- **Backend Maven Suite (H2 `MODE=PostgreSQL`):** `mvn -f backend/pom.xml test` → **`Tests run: 207, Failures: 0, Errors: 0, Skipped: 2`** (`BUILD SUCCESS`, `02:00 min`)
  - Added `EmailVerificationServiceIntegrationTest` (`2` tests)
  - Extended `LoginSecurityNotificationIntegrationTest` to assert `LOGIN_SUCCESS:` survives `revalidatePendingDeliveries(...)`
  - Updated `DatabaseFoundationTest` to assert `22` applied H2 migrations (`V1`–`V23`, excluding PG-only `V12`)
- **Live local ports observed:** PostgreSQL (`:5432`), Spring Boot (`:8080`, `{"status":"UP"}`), FastAPI (`:8000`, `{"status":"ok"}`), Vite (`:5173`).

## 3. Pending User Action
- Restart the running Spring Boot backend process on `:8080` so Flyway applies `V23` to PostgreSQL and loads the new endpoints and fixes.
- Live Gmail delivery remains disabled (`GMAIL_ENABLED=false`, `GMAIL_DRY_RUN=true`).
