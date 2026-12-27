# Task 1.17.3 Audit — Personalized Dashboard, Auth Hardening & Login Security Emails

**Status:** `DONE`  
**Date:** 2026-12-27  
**Flyway Migrations:** `V1`–`V22` (zero schema changes)  
**New Dependencies:** None

---

## 1. Implemented & Verified
- **Onboarding data preservation (`PreferencesStep.tsx`):** Preserves existing `minExpectedSalary`, `maxExpectedSalary`, `salaryCurrency`, `noticePeriodDays`, location `state`/`countryCode`/`remoteRegion`, and role priority ranks; blocks overwriting when initial fetch fails (`Retry loading preferences`).
- **Intelligent onboarding resumption (`AuthContext.tsx`, `LoginScreen.tsx`, `App.tsx`):** Added `resolveOnboardingRoute(status)` mapping backend `pendingSections` (`PERSONAL_INFO`, `EDUCATION`, `SKILLS`, `JOB_PREFERENCES`, `RESUME`) directly to the next incomplete step, or `/overview` when `onboardingCompleted = true`. Fixed stale closure by passing freshly fetched `status` directly from `LoginScreen.onSuccess(status)`.
- **Session isolation (`client.ts`, `AuthContext.tsx`):** Scoped single-flight token refresh and `401` retries to the originating `generationRef` so a late response from User A can never execute with User B's token. Zero `localStorage`/`sessionStorage`/`IndexedDB` usage.
- **Successful-login security email notifications (zero schema change):**
  - `LoginSecurityEmailProperties` (`app.notifications.login-email.enabled=false` default)
  - `LoginEmailTemplateRenderer` (white-background responsive HTML + plain-text MIME, conservative OS/browser extraction, localized date/time in user IANA timezone, zero raw UA/IP/tokens/tracking pixels; preview generated at `backend/target/login-email-preview.html`)
  - `LoginSecurityNotificationService` (`@TransactionalEventListener(AFTER_COMMIT)` on `LoginSucceededEvent` published strictly in `AuthServiceImpl.login(...)`, `NotificationType.SYSTEM_ALERT`, `inAppVisible = false`, unique `LOGIN_SUCCESS:<userId>:<eventId>` key, skips unverified/inactive accounts)
  - `EmailDeliveryWorkerService` routes `LOGIN_SUCCESS:` rows independently of job/match/threshold/quiet-hours checks while enforcing `ACTIVE`, `emailVerified = true`, and `recipientAllowlist`.
- **Dashboard aggregate API (`DashboardController.java`):** `GET /api/v1/dashboard/summary` returns strictly user-scoped `eligibleOpportunities`, `qualifiedMatches`, `unreadNotifications`, `applicationStats`, and `onboardingStatus`.
- **Personalized `/overview` dashboard (`DashboardPage.tsx`):** Timezone-aware greeting, honest unverified-email banner, 4 KPI cards, Top Match Spotlight (`TiltCard` + `MatchRing`), Profile & Resume Readiness, Current Application Status progress bars, Upcoming Interviews, and Recent Applications — each with independent loading, empty, and retry states and **zero** synthetic production data.

## 2. Verification Results
- **Frontend Production Build:** `npm run build` (`tsc --noEmit && vite build`) → **`BUILD SUCCESS`** (`935ms`, `dist/assets/index-*.css` `32.23 kB` / gzip `6.59 kB`, `dist/assets/index-*.js` `302.35 kB` / gzip `89.73 kB`)
- **AI Service:** `python -m pytest -v` → **`17 passed in 1.89s`**
- **Backend Maven Suite (H2 `MODE=PostgreSQL`):** `mvn -f backend/pom.xml test` → **`Tests run: 205, Failures: 0, Errors: 0, Skipped: 2`** (`BUILD SUCCESS`, `02:47 min`; 2 skipped are pre-existing opt-in live Gmail self-send tests)
  - New tests: `LoginSecurityNotificationIntegrationTest` (`2` tests), `DashboardControllerIntegrationTest` (`1` test)
- **Generated Login Email Preview:** `backend/target/login-email-preview.html`
- **Pending User Execution:** Enabling live Gmail login emails (`APP_NOTIFICATIONS_LOGIN_EMAIL_ENABLED=true`, `GMAIL_ENABLED=true`, `GMAIL_DRY_RUN=false`) and running a live full-stack walkthrough with verified recipient email.

## 3. Scope Compliance
- `V1`–`V22` untouched; zero new dependencies; zero real emails sent; no commits or pushes; Task 1.17.4 not started.
