# Task 1.17.11 — Notification Center, Eligibility Policy & Gmail Digest Audit

## Summary of Changes
1. **Single Source of Truth (`NotificationEligibilityService.java`):**
   - Added `COMPANY_UNVERIFIED`, `INVALID_JOB_URL`, `RESUME_NOT_PARSED`, `ROLE_OR_ELIGIBILITY_MISMATCH`, and `ALREADY_APPLIED` guards.
   - Fixed `JobPreference.minMatchScore` fallback from `> 0` to `>= 0` so explicit `0%` thresholds are preserved.
2. **Priority Policy (`NotificationPriorityPolicy.java`):**
   - Classifies qualified matches into `EXCEPTIONAL` (90–100%), `STRONG` (80–89.99%), `GOOD` (75–79.99%), and `BELOW_ALERT_THRESHOLD` without altering underlying match scores.
3. **Notification APIs (`NotificationController.java`, `NotificationService.java`, `NotificationRepository.java`):**
   - Added `GET /api/v1/notifications/summary` returning real user-scoped briefing counts, top spotlight, and server-level Gmail delivery availability flags (no secrets).
   - Extended `GET /api/v1/notifications` with optional `category` and `q` filters using `JpaSpecificationExecutor`.
4. **Gmail Daily Digest Renderer (`EmailTemplateRenderer.java`):**
   - Added `renderDigest(...)` (max 5 openings, inline CSS, dark-mode compatible, plain-text alternative, RFC 2047 UTF-8 subject encoding, safe URLs, zero tracking pixels, empty-digest suppression).
   - Safe local HTML preview generated at `backend/target/digest-email-preview.html` by `NotificationPolicyAndDigestTest` using isolated synthetic fixtures.
5. **Frontend Notification Center & Global Bell:**
   - Enabled `notifications` route in `navigation.ts` and lazy-loaded `NotificationsPage.tsx` in `App.tsx` (`18.88 kB` / `5.42 kB` gzip).
   - Added `NotificationContext.tsx`, `NotificationBellDropdown.tsx`, and `notificationUtils.ts`.

## Safety Verification
- **Real Gmail messages sent:** `0`
- **WhatsApp messages sent:** `0`
- **Live notification orchestration:** remained **disabled** (`NOTIFICATIONS_ORCHESTRATION_ENABLED=false`, `GMAIL_ENABLED=false`, `GMAIL_JOB_ALERTS_ENABLED=false`).
- **Existing Flyway migrations (`V1`–`V24`):** untouched.
- **`.env` / credentials / allowlists:** untouched.
- **New dependencies added:** `0`.
- **Commits / pushes:** `0`.

## Deliverable Classification
- `NotificationEligibilityService` + `NotificationPriorityPolicy`: **IMPLEMENTED** & **UNIT TEST VERIFIED**
- `GET /api/v1/notifications/summary` + extended filters: **IMPLEMENTED** & **BUILD VERIFIED**
- `EmailTemplateRenderer.renderDigest(...)`: **IMPLEMENTED** & **EMAIL PREVIEW VERIFIED** (`backend/target/digest-email-preview.html`)
- `NotificationContext`, `NotificationBellDropdown`, `NotificationsPage`: **IMPLEMENTED**, **UNIT TEST VERIFIED** (`notificationUtils.test.mjs`), & **BUILD VERIFIED**
- Live Gmail delivery: **LIVE DELIVERY NOT RUN** (strictly unauthorized in Task 1.17.11)
- Authenticated interactive browser screenshots: **NOT RUN** (requires interactive sign-in at `http://localhost:5173`)
