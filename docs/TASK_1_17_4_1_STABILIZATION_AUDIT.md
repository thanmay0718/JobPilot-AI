# Task 1.17.4.1 Audit — Gmail Delivery Configuration & API Stabilization

**Status:** `DONE`  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V23` (zero schema changes)  
**New Dependencies:** None

---

## 1. Objective 1 — Gmail Verification Configuration & Independent Controls
### Root Causes Identified
1. `app.notifications.gmail.recipient-allowlist`, `app.notifications.login-email.enabled`, and `app.frontend.base-url` were **not wired** in `backend/src/main/resources/application.properties`, so values placed in `backend/.env` did not bind properly.
2. There were no independent flags separating **verification emails**, **login security emails**, and **job alert emails**.

### Fixes Implemented
- Added `verificationEmailEnabled`, `loginEmailEnabled`, `jobAlertEmailEnabled` (all default `false`) and `hasCredentialsConfigured()` to [GmailProperties.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/notification/email/GmailProperties.java).
- Wired `GMAIL_VERIFICATION_ENABLED`, `GMAIL_LOGIN_EMAIL_ENABLED`, `GMAIL_JOB_ALERTS_ENABLED`, `GMAIL_RECIPIENT_ALLOWLIST`, `APP_NOTIFICATIONS_LOGIN_EMAIL_ENABLED`, `APP_SECURITY_SETTINGS_URL`, and `APP_FRONTEND_BASE_URL` in [application.properties](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/resources/application.properties).
- Updated [EmailVerificationService.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/user/service/EmailVerificationService.java) to allow verification emails independently of the job alert scheduler and return `CREDENTIALS_MISSING` when live credentials are absent.
- Updated [EmailDeliveryWorkerService.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/notification/email/EmailDeliveryWorkerService.java) to defer job alerts indefinitely when `loginEmailEnabled`/`verificationEmailEnabled` is set without `jobAlertEmailEnabled`.
- Added safe boolean diagnostics (`enabled`, `dryRun`, `credsConfigured`, `allowlistConfigured` — zero secret values) to [start-jobpilot.ps1](file:///c:/Users/bunny/JobPilot-AI/scripts/start-jobpilot.ps1).
- Updated [backend/.env.example](file:///c:/Users/bunny/JobPilot-AI/backend/.env.example) with placeholder keys only.
- Added window-focus `GET /api/v1/auth/me` refresh in [AuthContext.tsx](file:///c:/Users/bunny/JobPilot-AI/frontend/src/auth/AuthContext.tsx) so verifying in a second tab refreshes the dashboard automatically.

---

## 2. Objective 2 — Eliminating `PageImpl` Serialization Warning
- Created reusable [PageResponseDto.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/common/response/PageResponseDto.java) preserving exact top-level JSON fields: `content`, `number`, `size`, `totalElements`, `totalPages`, `first`, `last`, `empty`.
- Updated all **9** REST controllers returning `Page<T>`:
  - `ApplicationController`, `SavedJobController`, `UserJobController`, `MatchController`, `NotificationController`
  - `AdminCompanyController`, `AdminDiscoveryCollectionController`, `AdminJobController`, `AdminJobSourceController`
- Zero warning suppression hacks used; underlying `PageImpl` direct serialization is eliminated completely.

---

## 3. Exact Configuration Instructions (Windows PowerShell 5.1)
Keep defaults safe during development:
```env
GMAIL_ENABLED=false
GMAIL_DRY_RUN=true
GMAIL_VERIFICATION_ENABLED=false
GMAIL_LOGIN_EMAIL_ENABLED=false
GMAIL_JOB_ALERTS_ENABLED=false
GMAIL_RECIPIENT_ALLOWLIST=
```
To test **only** verification emails against an authorized inbox later:
```env
GMAIL_VERIFICATION_ENABLED=true
GMAIL_DRY_RUN=false
GMAIL_JOB_ALERTS_ENABLED=false
GMAIL_RECIPIENT_ALLOWLIST=your-authorized-test-inbox@gmail.com
```
Restart using `.\scripts\start-jobpilot.ps1`.
