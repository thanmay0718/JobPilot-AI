# Successful-Login Security Email Notifications

Implemented in `Task 1.17.3` using the existing `notifications` (`NotificationType.SYSTEM_ALERT`, `inAppVisible = false`) and `notification_delivery_logs` (`EMAIL`) tables — **zero schema changes required** (`V1`–`V22` intact).

## Trigger & Idempotency Rules
- **Trigger:** Strictly after `POST /api/v1/auth/login` commits (`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` on `LoginSucceededEvent`).
- **Never triggered on:** failed logins, registration alone, token refresh, `GET /api/v1/auth/me`, page reloads, dashboard fetches, or React rendering.
- **Idempotency key:** `LOGIN_SUCCESS:<userId>:<eventId>` where `eventId` is a fresh UUID per interactive login (never raw tokens and never a user-only key).
- **Safety gates:** Feature flag `app.notifications.login-email.enabled` (default `false`), global `GMAIL_ENABLED` (default `false`), `GMAIL_DRY_RUN` (default `true`), account `ACTIVE`, `emailVerified = true`, and `recipientAllowlist`.
- **Isolation from job alerts:** `EmailDeliveryWorkerService` routes `SYSTEM_ALERT` rows prefixed with `LOGIN_SUCCESS:` through `LoginEmailTemplateRenderer` without requiring a job, match, threshold, or quiet-hours check. Because `inAppVisible = false`, they never appear in the job alert feed.

## Email Design & Metadata Hygiene
- White-background responsive HTML + plain-text alternative (preview generated during tests at `backend/target/login-email-preview.html`).
- Localized date and time in the user's saved IANA timezone (default `Asia/Kolkata`).
- Device & browser labels derived conservatively from `User-Agent`; never includes raw `User-Agent`, full IP addresses, passwords, tokens, or tracking pixels.
- Security settings button is omitted unless `app.notifications.login-email.security-settings-url` is explicitly configured with a valid `http(s)` URL.

## Enabling Later (Owner-Approved Only)
```env
APP_NOTIFICATIONS_LOGIN_EMAIL_ENABLED=true
GMAIL_ENABLED=true
GMAIL_DRY_RUN=false
```
