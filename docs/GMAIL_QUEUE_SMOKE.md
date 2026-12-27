# One JobPilot email through the queue and worker

Use this manual test once, locally, with the OAuth sender's **own personal inbox**. Do not use an alias, group, forwarding address, shared mailbox or another person's address. Use the account you already tested directly. The harness requires the same plain address twice and relies on you to confirm ownership. It does not inspect account identity or read mail.

## Scope and isolation

The test seeds a synthetic verified user, email-only preferences, an active fictional job, a qualified match, a notification and exactly one pending EMAIL delivery. It starts at the queue. It does not test ingestion, matching, notification creation by the orchestrator, PostgreSQL, the scheduler or a production deployment.

Each invocation creates a randomly named H2 in-memory database in PostgreSQL compatibility mode with the project's H2 migrations. It never binds application datasource properties, loads the Boot application or starts scheduler beans. The real worker uses a private configuration and runs synchronously. No existing queue is queried. No need to start any services, import a database, change tracked configuration or set general Gmail delivery live.

## 1. Offline rehearsal

Use PowerShell 7, Java 21 and Maven at the repository root. Use the cached dependencies for offline Maven. Leave Google credentials unset during rehearsal. Stop any independently running delivery process for the test account. Avoid IDE rerunners, CI, Maven debug, HTTP tracing, transcripts and screen sharing.

```powershell
$env:GMAIL_ENABLED = 'false'
$env:GMAIL_DRY_RUN = 'true'
mvn -o -f backend/pom.xml "-Dtest=GmailQueueSmokeTest#offlineDryRun" test
mvn -o -f backend/pom.xml "-Dtest=GmailQueueSmokeTest" test
```

The first command must pass with one test and zero skips. Look for `OFFLINE synthetic reference … | dry inspected=1 prepared=1 PENDING attempts=0`. The dry worker renders the message without claiming the row, contacting OAuth, setting a provider ID or creating a marker. Zero inspected is a failure.

The second command runs all offline checks and skips the live method. Its SENT, UNKNOWN_OUTCOME and DEAD_LETTER outputs are **simulations**. Stop on any failure. The live invocation creates a new fixture and repeats the dry checks against that exact row before switching only its private worker to one submission.

## 2. Optional one-time live execution by the inbox owner

Run only if you intend one real message. Use a private, fresh local PowerShell 7 session with the same OS account, Java user home and machine for the whole procedure. Do not use a temporary or changing home directory. The nonsecret marker is `.jobpilot-queue-smoke.attempt` under Java's user home (normally `$HOME`). If present, stop and reconcile first. No other Gmail tests should be selected. Maven offline mode limits dependency downloads, **it does not prevent this explicit Gmail request**.

Use a local secret manager or these masked prompts. Never place values in Maven arguments, source files, application properties, test reports, screenshots or chat. Do not enable environment dumps or debug logging.

```powershell
$env:GMAIL_ENABLED = 'false'
$env:GMAIL_DRY_RUN = 'true'
if (Test-Path (Join-Path $HOME '.jobpilot-queue-smoke.attempt')) { throw 'Reconcile prior attempt first' }
try {
    $env:GMAIL_SENDER_ADDRESS = Read-Host 'Your previously tested OAuth sender inbox' -MaskInput
    $env:GMAIL_SMOKE_RECIPIENT = Read-Host 'Confirm the identical inbox you control' -MaskInput
    $env:GMAIL_CLIENT_ID = Read-Host 'Client ID' -MaskInput
    $env:GMAIL_CLIENT_SECRET = Read-Host 'Client secret' -MaskInput
    $env:GMAIL_REFRESH_TOKEN = Read-Host 'Refresh token' -MaskInput
    mvn -o -f backend/pom.xml "-Dtest=GmailQueueSmokeTest#liveSelfSend" "-Djobpilot.queue.smoke=send-one-to-my-own-inbox" test
} finally {
    'GMAIL_CLIENT_ID','GMAIL_CLIENT_SECRET','GMAIL_REFRESH_TOKEN','GMAIL_SENDER_ADDRESS','GMAIL_SMOKE_RECIPIENT' |
        ForEach-Object { Remove-Item -LiteralPath "Env:$_" -ErrorAction SilentlyContinue }
}
```

The exact method selector and explicit opt-in are both required. A skipped test proves nothing. The worker checks the singleton queue, row ID, channel, claim, submission timestamp, attempt count and exact rendered synthetic MIME apart from its random multipart boundary. Just before the provider call it exclusively creates the marker with the printed reference. A second invocation on this home cannot submit while the marker exists. The marker also blocks automatic Maven reruns after a crash. There is one delivery attempt, no retry cycle, and no second live invocation to test deduplication.

## 3. Record the evidence

Keep only the reference, status, counts, timestamp and inbox observation. Do not share raw logs or mailbox screenshots.

| Evidence | Meaning |
| --- | --- |
| LIVE dry line, one inspected and prepared | The exact row is PENDING with zero attempts before submission |
| PROCESSING guard | The worker claimed the sole EMAIL row and recorded submission start at attempt 1 of 1 |
| LIVE SENT accepted=1 and one passing test, zero skipped | Gmail returned a nonblank ID and the worker persisted SENT, sent time, one attempt and no scheduled retry in the isolated database |
| One matching received message in the inbox | User-confirmed receipt for this run |

Search the controlled inbox for the printed UUID and `[SYNTHETIC TEST] No real vacancy`. Confirm the reference in the subject and body, the fictional company, and a single received message. Also check Spam, All Mail and Sent. A self-send may appear in one conversation. A Sent copy alone is insufficient evidence of inbox placement. Record delivery outside the inbox separately.

## 4. Ambiguity and cleanup

- On timeout, crash, missing output, UNKNOWN_OUTCOME, PROCESSING, a provider error or failure to persist the outcome, **do not rerun**. A message may have been accepted even without a SENT row. The marker can exist before OAuth succeeds.
- Search Sent and the recipient mailbox by the marker reference, allow for delay, and reconcile any provider evidence. An empty search alone does not establish failure. Never retry an accepted or uncertain attempt. Keep the marker while uncertain. If the test failed before submission, correct the cause first. Only after confirming non-submission and deliberately authorizing a new test may the owner manually archive the marker outside the repository.
- Closing the test context disposes of the in-memory database. No external data needs removal. Close the private shell after the prompts clear. Leave the marker in place after success to prevent accidental repeats. The owner can delete the synthetic mailbox message after recording receipt. Do not clear real queues, change global worker settings or commit local artifacts.
