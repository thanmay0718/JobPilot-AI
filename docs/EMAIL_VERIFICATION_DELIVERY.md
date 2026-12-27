# Email Verification Delivery — JobPilot AI

Implemented in `Stage A — Task 1.17.3.2` using the existing Gmail OAuth 2.0 infrastructure (`GmailApiClient`, `GmailProperties`) with **zero** new dependencies.

## How Raw Verification Tokens Are Handled
- Only the **SHA-256 digest** (`token_hash`) is stored in `email_verification_tokens`.
- The raw random token is generated in memory, embedded inside a URL **fragment** (`<frontendBaseUrl>/verify-email#token=<raw>`), rendered into MIME HTML + plain text by `VerificationEmailTemplateRenderer`, and passed to `GmailApiClient` without ever being written to database rows, delivery logs, query strings, or application logs.
- `VerifyEmailScreen` (`/verify-email`) reads the fragment, strips it immediately via `window.history.replaceState(...)`, and requires an explicit button click (`POST /api/v1/auth/email-verification/confirm`).

## Truthful Delivery Statuses
- `DELIVERY_DISABLED` — `GMAIL_ENABLED=false`; no cooldown consumed and no existing token invalidated.
- `RECIPIENT_NOT_ALLOWLISTED` — live mode fails closed when recipient allowlist is empty or excludes the user.
- `DRY_RUN_PREPARED` — token issued and email rendered, zero external Gmail API calls.
- `GMAIL_ACCEPTED` — Gmail API accepted submission (distinct from inbox receipt).
- `UNKNOWN_OUTCOME` / `DELIVERY_FAILED` — safe failure reporting without blind retries.
- `ALREADY_VERIFIED` — idempotent response for verified accounts.
