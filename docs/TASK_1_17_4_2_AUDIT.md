# Task 1.17.4.2 Audit — Email Verification Confirmation & Subject Encoding

**Status:** `DONE`  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V23` (zero schema changes)  
**New Dependencies:** None

---

## 1. Root Causes Confirmed & Fixed

### A. React `StrictMode` Double-Effect Lost `#token=...`
- **Root cause:** `VerifyEmailScreen.tsx` previously extracted `#token=...` inside `useEffect` and immediately stripped the hash with `window.history.replaceState(...)`. Under React 19 `<StrictMode>` in dev mode, the effect ran twice: run #1 stripped the hash and set token state, then run #2 saw `window.location.hash === ""` and overwrote status with `'missing'` (**"No verification token was found in this link."**).
- **Fix:** In [VerifyEmailScreen.tsx](file:///c:/Users/bunny/JobPilot-AI/frontend/src/features/auth/VerifyEmailScreen.tsx), extracted the token **synchronously** inside `useState(() => extractTokenFromHash())` before any effect executes, left `useEffect` to only strip the fragment once, kept `<StrictMode>` enabled, added a `submittingRef` double-submit guard, and called `refreshUser()` immediately on successful confirmation so the dashboard warning banner disappears automatically.

### B. Non-ASCII Email `Subject:` Encoding
- **Root cause:** `VerificationEmailTemplateRenderer` and `LoginEmailTemplateRenderer` wrote raw `Subject:` headers into RFC 2822 MIME without RFC 2047 UTF-8 Base64 encoding, causing the em-dash (`—`) in `"Verify your email address — JobPilot AI"` to render as mojibake in Gmail.
- **Fix:** Made `EmailTemplateRenderer.encodeHeaderUtf8(...)` `public static` and reused it in both [VerificationEmailTemplateRenderer.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/notification/email/VerificationEmailTemplateRenderer.java) and [LoginEmailTemplateRenderer.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/notification/email/LoginEmailTemplateRenderer.java).

---

## 2. Verification Results
- **Frontend Build (`npm run build`):** **`BUILD SUCCESS`** (`1.02s`, `dist/assets/index-*.js` `330.08 kB` / gzip `96.90 kB`)
- **AI Service (`python -m pytest -v`):** **`17 passed in 1.18s`**
- **Backend Focused Tests:** `EmailVerificationServiceIntegrationTest` (asserts decoded raw MIME contains `Subject: =?UTF-8?B?`) & `LoginSecurityNotificationIntegrationTest`.
- **Restart Note:** Restart the running Spring Boot backend (`:8080`) so the updated `VerificationEmailTemplateRenderer` and `LoginEmailTemplateRenderer` bytecode is active for live emails.
