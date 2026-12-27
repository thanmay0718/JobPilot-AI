# Gmail API Setup Guide — JobPilot AI

This guide walks through configuring a dedicated sender Gmail account for JobPilot AI using official Google Cloud OAuth 2.0 practices. **Never commit credentials or paste them into chat.**

> Official references:
> - [Gmail API `users.messages.send`](https://developers.google.com/gmail/api/reference/rest/v1/users.messages/send)
> - [Gmail API OAuth 2.0 Scopes](https://developers.google.com/gmail/api/auth/scopes)
> - [Google OAuth 2.0 for Web / Installed Apps](https://developers.google.com/identity/protocols/oauth2)

---

## Step 1: Create a Google Cloud Project
1. Go to [Google Cloud Console](https://console.cloud.google.com/).
2. Create a new project (e.g., `jobpilot-ai-dev`).

## Step 2: Enable the Gmail API
1. Navigate to **APIs & Services → Library**.
2. Search for **Gmail API** and click **Enable**.

## Step 3: Configure OAuth Consent Screen
1. Go to **APIs & Services → OAuth consent screen**.
2. Select **External** (or Internal if using Google Workspace).
3. Fill in app name (`JobPilot AI`), user support email, and developer contact email.
4. Under **Scopes**, add only the minimum send scope:
   - `https://www.googleapis.com/auth/gmail.send`
5. Under **Test users**, add your dedicated sender Gmail address.

## Step 4: Create OAuth 2.0 Client Credentials
1. Go to **APIs & Services → Credentials → Create Credentials → OAuth client ID**.
2. Choose **Desktop app** (simplest for local dev) or **Web application**.
3. Save the generated **Client ID** and **Client Secret** locally outside Git.

## Step 5: Obtain a Refresh Token
Using the OAuth 2.0 authorization code flow (`access_type=offline`, `prompt=consent`, scope `https://www.googleapis.com/auth/gmail.send`), exchange the authorization code against `https://oauth2.googleapis.com/token` to receive a `refresh_token`.

## Step 6: Test one message in isolation

Run from the repository root with Java 21 and Maven. The normal test uses a mock HTTP server for OAuth and Gmail. The live method is skipped by default.

```powershell
mvn -f backend/pom.xml "-Dtest=GmailLiveSmokeTest" test
```

For one **real send**, use a private local PowerShell 7 session outside CI. Keep the scheduler disabled. Load credentials from a local secret manager or the masked prompts below. Never put secret values in command arguments, files in the repository, logs or chat. Avoid debug and HTTP trace logging.

```powershell
$env:GMAIL_ENABLED = "false"
$env:GMAIL_DRY_RUN = "true"
$env:GMAIL_CLIENT_ID = Read-Host "OAuth client ID" -MaskInput
$env:GMAIL_CLIENT_SECRET = Read-Host "OAuth client secret" -MaskInput
$env:GMAIL_REFRESH_TOKEN = Read-Host "OAuth refresh token" -MaskInput
$env:GMAIL_SENDER_ADDRESS = Read-Host "Authorized sender address"
$env:GMAIL_SMOKE_RECIPIENT = Read-Host "One test inbox you control"
mvn -f backend/pom.xml "-Dtest=GmailLiveSmokeTest#sendOneLive" "-Djobpilot.gmail.smoke=send-one" test
```

Close this session afterward. The exact selector and one-command opt-in authorize a direct send even with the worker disabled and dry-run on. No application startup, scheduler, queue, database or worker allowlist is involved. Each invocation attempts one message without application retries. Use one plain address per prompt.

## Step 7: Check acceptance and receipt separately

Confirm the live method ran with zero skips. The acceptance message means the OAuth refresh worked and Gmail returned a message ID. Search the recipient inbox for `[SYNTHETIC TEST] JobPilot Gmail smoke` and the printed reference. Check Spam and All Mail too. Confirm the body reference matches and there is one copy. If the outcome is uncertain, check the sender's Sent folder and recipient mailbox before rerunning. Another invocation creates a new message.

This test does not verify worker scheduling, eligibility, queue claims, retries or persistence. A worker dry run inspecting zero items supplies no evidence of OAuth or delivery.

## Optional queue and worker verification

Follow the [one-record runbook](GMAIL_QUEUE_SMOKE.md) to exercise the worker with isolated synthetic data. The direct adapter test above bypasses this path.

## Step 8: Revoke Credentials Safely
If credentials are ever compromised, revoke access immediately at [Google Account Permissions](https://myaccount.google.com/permissions) and delete/rotate the OAuth client in Google Cloud Console.
