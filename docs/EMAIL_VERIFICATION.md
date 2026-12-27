# Email Verification — JobPilot AI

Implemented in `Task 1.17.3.1` with forward-only Flyway migration `V23__add_email_verification_and_custom_roles.sql`.

## Endpoints
- `POST /api/v1/auth/email-verification/request` (Bearer JWT required)
  - Targets **only** the authenticated account's registered email address.
  - Enforces a 60-second resend cooldown, invalidates prior unused tokens, and stores **only** the SHA-256 digest (`token_hash`) with a 24-hour expiration.
  - Returns masked email (e.g., `t*****@gmail.com`) and explicit `DELIVERY_DISABLED` status when `GMAIL_ENABLED=false` or `GMAIL_DRY_RUN=true` (never falsely claims email was sent).
- `POST /api/v1/auth/email-verification/confirm` (Public, `POST` only — never auto-verifies on HTTP `GET`)
  - Accepts `{ "token": "..." }`, validates digest, expiry, single-use (`used_at IS NULL`), non-invalidation, active account, and email snapshot match.
  - Marks `email_verified = true`, `email_verified_at = now`, and invalidates any other active tokens for the user.

## Security Guarantees
- Zero raw verification tokens stored in PostgreSQL or written to logs.
- Zero arbitrary recipient addresses accepted from the frontend.
- Unverified users cannot receive job alerts or login security emails.
