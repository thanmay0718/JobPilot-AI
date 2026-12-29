# Recovery for a blocked discovery pass

Run commands from the repository root in Windows PowerShell.

## PostgreSQL is unreachable

```powershell
Get-Service -Name postgresql-x64-18
Test-NetConnection -ComputerName 127.0.0.1 -Port 5432
```

Check that the Windows service uses the intended existing development cluster. If it is stopped, start that service in Windows Services with an authorized account. If the service manager refuses access, use the host Windows session. Do not initialize another cluster, remove lock files, change authentication or reset data.

## Provider lookup fails

```powershell
Resolve-DnsName boards-api.greenhouse.io
Resolve-DnsName api.ashbyhq.com
```

Use an environment with permitted public HTTPS and DNS access. A failed name lookup has no HTTP status. Keep the existing host validation and throttling. Observe provider cooldowns before retrying.

## Partial collection or invalid scope

- Verify the exact six active codes, the platform and the corresponding tenant listed in [live job ingestion](LIVE_JOB_INGESTION.md). A missing or extra source in the restricted configuration blocks startup.
- Confirm the scheduled run belongs to the current pass. Record missing or rejected items separately. Keep matching, delivery and automatic stale-run recovery off.
- Restricted collection leaves unseen observations unchanged. Restricted expiration considers only past explicit deadlines on jobs whose entire source history is allowed. Unknown and mixed-source histories are skipped.
- Check for a leftover running collection after an interrupted pass. Use the existing administrator recovery procedure after verifying ownership and timeout. Never clear a run by direct SQL.

Repeat the read-only baseline and the [runbook](AUTOMATIC_DISCOVERY_RUNBOOK.md) when the blockers are resolved.
