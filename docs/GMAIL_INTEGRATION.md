# Gmail Integration & Reliable Email Delivery Engine (Task 1.13)

## 1. Overview

JobPilot AI delivers personalized job match alerts using a dedicated application sender account via the **Gmail API (`users.messages.send`)** with **OAuth 2.0** (`refresh_token` grant). Candidates receive emails at their **verified** account email address—they do not need to connect their personal Gmail accounts.

Built with **zero new external dependencies**: Spring Boot `RestClient`, Java 21 `java.util.Base64`, and Jackson `ObjectMapper`.

```mermaid
flowchart LR
    S["EmailDeliveryScheduler\n(enabled=false, dry-run=true)"] --> REC["recoverStaleClaims()\n(submitted -> UNKNOWN_OUTCOME;\nunsubmitted -> PENDING)"]
    S --> Q["findClaimableDeliveries()\n(channel=EMAIL, PENDING or due RETRY_SCHEDULED)"]
    Q --> CL["tryClaimDelivery()\n(atomic conditional UPDATE -> PROCESSING)"]
    CL --> VAL["prepareAndValidate()\n(active user, verified email, allowlist,\nemail pref, quiet hours, job, match)"]
    VAL -->|Cancel / Defer| UP["CANCELLED / DEFERRED"]
    VAL -->|Ready| SUB["Mark submission_started_at\n(commit TX)"]
    SUB --> GM["GmailApiClient\n(OUTSIDE DB TX)"]
    GM -->|200 id| SENT["SENT + provider_message_id"]
    GM -->|429 / 5xx / connect| RT["RETRY_SCHEDULED\n(or DEAD_LETTER)"]
    GM -->|400 / 401 / auth| FL["FAILED"]
    GM -->|timeout after submit| UNK["UNKNOWN_OUTCOME\n(no blind retry)"]
```

## 2. Operating Modes

| Mode | Configuration | Behavior |
| --- | --- | --- |
| `DISABLED` (default) | `GMAIL_ENABLED=false` | No scheduler bean registered, no processing, no Gmail API calls. Starts cleanly with empty credentials. |
| `DRY_RUN` (safe default) | `GMAIL_ENABLED=true`, `GMAIL_DRY_RUN=true` | Validates eligibility, renders HTML + plain-text email, makes **no** Gmail API calls, does **not** mark rows `SENT`, does **not** consume attempt counts. |
| `LIVE` | `GMAIL_ENABLED=true`, `GMAIL_DRY_RUN=false` + credentials | Requires `clientId`, `clientSecret`, `refreshToken`, `senderAddress`. Enforces optional `recipientAllowlist`. Never enable without explicit approval. |

## 3. OAuth 2.0 & Credential Security

- Minimum required scope: **`https://www.googleapis.com/auth/gmail.send`** (send-only; no mailbox read/modify/delete access).
- `GmailOAuthTokenProvider` uses a `ReentrantLock` for thread-safe token refresh with a 60-second expiry safety buffer.
- Never logs credentials, access tokens, refresh tokens, recipients, MIME payloads, or raw provider error bodies.

## 4. Database Claiming & Ambiguous Outcome Strategy (`V21`)

- Forward-only `V21__add_email_delivery_claiming_and_states.sql` adds `locked_at`, `locked_by`, `submission_started_at`, expands `chk_notif_delivery_status` with `PROCESSING` and `UNKNOWN_OUTCOME`, and adds claiming/recovery indexes.
- Atomic conditional `UPDATE` (`tryClaimDelivery`) guarantees two concurrent workers never send the same row.
- **Ambiguous post-submit timeout / crash** (when `submission_started_at IS NOT NULL`): transitions to **`UNKNOWN_OUTCOME`** rather than blindly retrying, prioritizing duplicate prevention over silent double-sends. Gmail API does **not** guarantee idempotency on custom `Message-ID` headers.
- **Definite pre-submit failure** (`submission_started_at IS NULL` or `ConnectException`/`UnknownHostException`): safe to return to `PENDING` or `RETRY_SCHEDULED` with bounded backoff (`Retry-After` honored on HTTP `429`).

## 5. Configuration (`app.notifications.gmail.*`)

| Env Var | Default | Purpose |
| --- | --- | --- |
| `GMAIL_ENABLED` | `false` | Master switch for email delivery scheduler |
| `GMAIL_DRY_RUN` | `true` | Safe dry-run mode (no Gmail calls) |
| `GMAIL_CLIENT_ID` | *(empty)* | Google OAuth Client ID |
| `GMAIL_CLIENT_SECRET` | *(empty)* | Google OAuth Client Secret |
| `GMAIL_REFRESH_TOKEN` | *(empty)* | OAuth refresh token (`gmail.send` scope) |
| `GMAIL_SENDER_ADDRESS` | *(empty)* | Verified sender email address |
| `GMAIL_SENDER_NAME` | `JobPilot AI` | Display name in `From:` header |
| `GMAIL_BATCH_SIZE` | `10` | Claimable rows per batch |
| `GMAIL_MAX_PER_RUN` | `10` | Max emails per scheduled cycle |
| `GMAIL_MAX_RETRIES` | `3` | Max retry attempts before `DEAD_LETTER` |
| `GMAIL_RETRY_BASE_DELAY_SECONDS` | `60` | Exponential backoff base |
| `GMAIL_LEASE_TIMEOUT_MINUTES` | `5` | Stale `PROCESSING` recovery timeout |
| `GMAIL_CONNECT_TIMEOUT_MS` | `3000` | HTTP connect timeout |
| `GMAIL_READ_TIMEOUT_MS` | `15000` | HTTP read timeout |

## 6. HTML Email Preview

Running `EmailTemplateRendererTest` writes a synthetic responsive HTML preview to:
`backend/target/email-preview.html`
