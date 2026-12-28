<#
.SYNOPSIS
    Starts, checks, or stops JobPilot AI local services on Windows PowerShell 5.1+.
.DESCRIPTION
    Single-command launcher for FastAPI AI service (:8000), Spring Boot backend (:8080),
    and React Vite frontend (:5173).
    - Safely parses backend/.env without executing it or printing secret values.
    - Detects missing, blank, and duplicate configuration keys.
    - Preserves existing AI_SERVICE_API_KEY (never overwrites a configured key).
    - Never terminates unrelated or user-managed processes without authorization.
    - Verifies authenticated backend-to-AI communication via /internal/v1/health/auth.
    - Keeps real Gmail delivery disabled by default (GMAIL_ENABLED=false, GMAIL_DRY_RUN=true).
#>
[CmdletBinding()]
param(
    [switch]$Status,
    [switch]$Stop,
    [switch]$CheckOnly
)

$ErrorActionPreference = 'Stop'
$RepoRoot = Split-Path -Parent $PSScriptRoot
$BackendDir = Join-Path $RepoRoot 'backend'
$BackendEnv = Join-Path $BackendDir '.env'
$AiDir = Join-Path $RepoRoot 'ai-service'
$FrontendDir = Join-Path $RepoRoot 'frontend'
$PidFile = Join-Path $RepoRoot '.jobpilot-launcher.pids.json'

function Read-EnvFileSafely([string]$Path) {
    $result = @{
        Values = @{}
        Duplicates = New-Object System.Collections.Generic.List[string]
        BlankKeys = New-Object System.Collections.Generic.List[string]
        Exists = (Test-Path $Path)
    }
    if (-not $result.Exists) { return $result }

    $seen = @{}
    foreach ($rawLine in (Get-Content $Path)) {
        $line = $rawLine.Trim()
        if ($line -eq '' -or $line.StartsWith('#')) { continue }
        if ($line -match '^([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
            $k = $Matches[1]
            $v = $Matches[2].Trim()
            if (($v.StartsWith('"') -and $v.EndsWith('"') -and $v.Length -ge 2) -or
                ($v.StartsWith("'") -and $v.EndsWith("'") -and $v.Length -ge 2)) {
                $v = $v.Substring(1, $v.Length - 2)
            }
            if ($seen.ContainsKey($k)) {
                if (-not $result.Duplicates.Contains($k)) {
                    $result.Duplicates.Add($k)
                }
            }
            $seen[$k] = $true
            $result.Values[$k] = $v
            if ([string]::IsNullOrWhiteSpace($v)) {
                if (-not $result.BlankKeys.Contains($k)) {
                    $result.BlankKeys.Add($k)
                }
            }
        }
    }
    return $result
}

function Get-ConfigValue([hashtable]$EnvMap, [string]$Key, [string]$DefaultValue = '') {
    $procVal = [Environment]::GetEnvironmentVariable($Key, 'Process')
    if (-not [string]::IsNullOrWhiteSpace($procVal)) { return $procVal }
    if ($EnvMap.ContainsKey($Key) -and -not [string]::IsNullOrWhiteSpace($EnvMap[$Key])) {
        return $EnvMap[$Key]
    }
    return $DefaultValue
}

function Test-ValidHttpUrl([string]$Url) {
    if ([string]::IsNullOrWhiteSpace($Url)) { return $false }
    try {
        $u = [Uri]$Url
        return ($u.Scheme -eq 'http' -or $u.Scheme -eq 'https') -and (-not [string]::IsNullOrWhiteSpace($u.Host))
    } catch {
        return $false
    }
}

function Get-PortOwner([int]$Port) {
    $conn = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($null -eq $conn) { return $null }
    $procId = $conn.OwningProcess
    $procName = 'unknown'
    $cmdLine = ''
    try {
        $wmi = Get-CimInstance Win32_Process -Filter "ProcessId = $procId" -ErrorAction SilentlyContinue
        if ($wmi) {
            $procName = $wmi.Name
            $cmdLine = [string]$wmi.CommandLine
        }
    } catch {}
    return @{
        Port = $Port
        Pid = $procId
        Name = $procName
        CommandLine = $cmdLine
    }
}

function Test-HttpOk([string]$Url, [int]$TimeoutSec = 3, [hashtable]$Headers = @{}) {
    try {
        $r = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec $TimeoutSec -Headers $Headers
        return @{ Ok = ($r.StatusCode -eq 200); StatusCode = [int]$r.StatusCode; Content = $r.Content }
    } catch {
        $code = 0
        if ($_.Exception.Response -and $_.Exception.Response.StatusCode) {
            $code = [int]$_.Exception.Response.StatusCode
        }
        return @{ Ok = $false; StatusCode = $code; Content = '' }
    }
}

function Test-PostgresTcp([string]$JdbcUrl) {
    $pgHost = '127.0.0.1'
    $pgPort = 5432
    if ($JdbcUrl -match '^jdbc:postgresql://([^:/]+)(?::(\d+))?/') {
        $pgHost = $Matches[1]
        if ($Matches[2]) { $pgPort = [int]$Matches[2] }
    }
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $iar = $client.BeginConnect($pgHost, $pgPort, $null, $null)
        if (-not $iar.AsyncWaitHandle.WaitOne(2000, $false)) {
            return @{ Reachable = $false; Host = $pgHost; Port = $pgPort }
        }
        $client.EndConnect($iar)
        return @{ Reachable = $true; Host = $pgHost; Port = $pgPort }
    } catch {
        return @{ Reachable = $false; Host = $pgHost; Port = $pgPort }
    } finally {
        $client.Close()
    }
}

function Wait-HttpHealth([string]$Url, [int]$TimeoutSeconds = 60) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $res = Test-HttpOk -Url $Url -TimeoutSec 2
        if ($res.Ok) { return $true }
        Start-Sleep -Milliseconds 600
    }
    return $false
}

function Start-ScopedProcess([string]$FilePath, [string[]]$ArgumentList, [string]$WorkingDirectory, [hashtable]$EnvOverrides) {
    $saved = @{}
    foreach ($k in $EnvOverrides.Keys) {
        $saved[$k] = [Environment]::GetEnvironmentVariable($k, 'Process')
        [Environment]::SetEnvironmentVariable($k, [string]$EnvOverrides[$k], 'Process')
    }
    try {
        return Start-Process -FilePath $FilePath -ArgumentList $ArgumentList -WorkingDirectory $WorkingDirectory -PassThru -NoNewWindow:$false
    } finally {
        foreach ($k in $saved.Keys) {
            [Environment]::SetEnvironmentVariable($k, $saved[$k], 'Process')
        }
    }
}

function Stop-OwnedProcessTree([int]$ProcessId) {
    if ($ProcessId -le 0) { return }
    try {
        $p = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
        if ($null -ne $p) {
            & taskkill.exe /PID $ProcessId /T /F 2>$null | Out-Null
        }
    } catch {}
}

function Show-StatusReport([hashtable]$EnvMap) {
    $aiBaseUrl = (Get-ConfigValue $EnvMap 'AI_SERVICE_BASE_URL' 'http://127.0.0.1:8000').TrimEnd('/')
    $aiKey = Get-ConfigValue $EnvMap 'AI_SERVICE_API_KEY' ''
    $dbUrl = Get-ConfigValue $EnvMap 'DB_URL' ''

    $pg = Test-PostgresTcp $dbUrl
    $p8000 = Get-PortOwner 8000
    $p8080 = Get-PortOwner 8080
    $p5173 = Get-PortOwner 5173

    $aiHealth = Test-HttpOk "$aiBaseUrl/health"
    $aiAuth = @{ Ok = $false; StatusCode = 0 }
    if ($aiHealth.Ok -and -not [string]::IsNullOrWhiteSpace($aiKey)) {
        $aiAuth = Test-HttpOk "$aiBaseUrl/internal/v1/health/auth" 3 @{ 'X-Service-Key' = $aiKey }
    }
    $beHealth = Test-HttpOk 'http://localhost:8080/api/v1/health'
    $feHealth = Test-HttpOk 'http://localhost:5173/'

    Write-Host ''
    Write-Host '=== JobPilot AI Status ==='
    Write-Host "  PostgreSQL  : reachable=$($pg.Reachable) ($($pg.Host):$($pg.Port))"
    Write-Host "  AI (:8000)  : listening=$($null -ne $p8000), pid=$(if($p8000){$p8000.Pid}else{'none'}), health=$($aiHealth.Ok), authCheck=$($aiAuth.Ok) (HTTP $($aiAuth.StatusCode))"
    Write-Host "  API (:8080) : listening=$($null -ne $p8080), pid=$(if($p8080){$p8080.Pid}else{'none'}), health=$($beHealth.Ok)"
    Write-Host "  UI (:5173)  : listening=$($null -ne $p5173), pid=$(if($p5173){$p5173.Pid}else{'none'}), health=$($feHealth.Ok)"
    Write-Host ''

    $allReady = $pg.Reachable -and $aiHealth.Ok -and $aiAuth.Ok -and $beHealth.Ok -and $feHealth.Ok
    return @{
        AllReady = $allReady
        PgReachable = $pg.Reachable
        AiHealthOk = $aiHealth.Ok
        AiAuthOk = $aiAuth.Ok
        AiAuthStatus = $aiAuth.StatusCode
        BeHealthOk = $beHealth.Ok
        FeHealthOk = $feHealth.Ok
    }
}

if ($Stop) {
    if (-not (Test-Path $PidFile)) {
        Write-Host '[JobPilot] No launcher-owned PID file found. Nothing stopped.'
        exit 0
    }
    $owned = Get-Content $PidFile -Raw | ConvertFrom-Json
    foreach ($entry in $owned) {
        Write-Host "[JobPilot] Stopping launcher-owned $($entry.Name) (PID $($entry.Pid))..."
        Stop-OwnedProcessTree -ProcessId ([int]$entry.Pid)
    }
    Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
    Write-Host '[JobPilot] Launcher-owned services stopped.'
    exit 0
}

$parsedEnv = Read-EnvFileSafely $BackendEnv
$envMap = $parsedEnv.Values

if ($Status) {
    $st = Show-StatusReport $envMap
    if ($st.AllReady) { exit 0 } else { exit 2 }
}

Write-Host '[JobPilot] Validating local configuration...'
if (-not $parsedEnv.Exists) {
    Write-Host '[JobPilot] WARNING: backend/.env not found. Using current process environment variables only.'
}
if ($parsedEnv.Duplicates.Count -gt 0) {
    throw ("Duplicate keys detected in backend/.env: " + ($parsedEnv.Duplicates -join ', ') + '. Remove duplicates before starting.')
}

$jwtSecret = Get-ConfigValue $envMap 'JWT_SECRET'
$dbUrl = Get-ConfigValue $envMap 'DB_URL'
$dbUser = Get-ConfigValue $envMap 'DB_USERNAME'
$dbPass = Get-ConfigValue $envMap 'DB_PASSWORD'
$aiBaseUrl = (Get-ConfigValue $envMap 'AI_SERVICE_BASE_URL' 'http://127.0.0.1:8000').TrimEnd('/')
$aiKey = Get-ConfigValue $envMap 'AI_SERVICE_API_KEY'

if ([string]::IsNullOrWhiteSpace($jwtSecret)) {
    throw 'JWT_SECRET is missing or blank. Configure JWT_SECRET in backend/.env before starting.'
}
if ([string]::IsNullOrWhiteSpace($dbUrl) -or [string]::IsNullOrWhiteSpace($dbUser)) {
    throw 'DB_URL or DB_USERNAME is missing or blank. Configure PostgreSQL settings in backend/.env.'
}
if (-not (Test-ValidHttpUrl $aiBaseUrl)) {
    throw "AI_SERVICE_BASE_URL is invalid: '$aiBaseUrl'. Expected http:// or https:// URL."
}

$existing8000 = Get-PortOwner 8000
$existing8080 = Get-PortOwner 8080
$existing5173 = Get-PortOwner 5173

$generatedTempKey = $false
if ([string]::IsNullOrWhiteSpace($aiKey)) {
    if ($null -ne $existing8000 -or $null -ne $existing8080) {
        throw 'AI_SERVICE_API_KEY is missing, and port 8000 or 8080 is already running. Configure a persistent AI_SERVICE_API_KEY in backend/.env and restart services so both share the exact same key.'
    }
    $bytes = New-Object byte[] 24
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $aiKey = [Convert]::ToBase64String($bytes)
    $generatedTempKey = $true
    Write-Host '[JobPilot] AI_SERVICE_API_KEY not set in backend/.env; generated session-only shared key (not printed).'
} else {
    Write-Host '[JobPilot] Using configured AI_SERVICE_API_KEY from environment/backend/.env (preserved, not printed).'
}

# Safe Gmail defaults
$gmailEnabled = Get-ConfigValue $envMap 'GMAIL_ENABLED' 'false'
$gmailDryRun = Get-ConfigValue $envMap 'GMAIL_DRY_RUN' 'true'
$gmailVerifEnabled = Get-ConfigValue $envMap 'GMAIL_VERIFICATION_ENABLED' 'false'
$gmailLoginEnabled = Get-ConfigValue $envMap 'GMAIL_LOGIN_EMAIL_ENABLED' 'false'
$gmailJobAlertsEnabled = Get-ConfigValue $envMap 'GMAIL_JOB_ALERTS_ENABLED' 'false'
$credsPresent = (-not [string]::IsNullOrWhiteSpace((Get-ConfigValue $envMap 'GMAIL_CLIENT_ID'))) -and
                (-not [string]::IsNullOrWhiteSpace((Get-ConfigValue $envMap 'GMAIL_CLIENT_SECRET'))) -and
                (-not [string]::IsNullOrWhiteSpace((Get-ConfigValue $envMap 'GMAIL_REFRESH_TOKEN'))) -and
                (-not [string]::IsNullOrWhiteSpace((Get-ConfigValue $envMap 'GMAIL_SENDER_ADDRESS')))
$allowlistSet = -not [string]::IsNullOrWhiteSpace((Get-ConfigValue $envMap 'GMAIL_RECIPIENT_ALLOWLIST'))

Write-Host "[JobPilot] Config check: envFile=$($parsedEnv.Exists), jwtConfigured=true, dbConfigured=true, aiBaseUrlValid=true, aiKeyConfigured=true, tempKey=$generatedTempKey"
Write-Host "[JobPilot] Gmail check : enabled=$gmailEnabled, dryRun=$gmailDryRun, verif=$gmailVerifEnabled, login=$gmailLoginEnabled, jobAlerts=$gmailJobAlertsEnabled, credsConfigured=$credsPresent, allowlistConfigured=$allowlistSet"

$pg = Test-PostgresTcp $dbUrl
if (-not $pg.Reachable) {
    throw "PostgreSQL is not reachable at $($pg.Host):$($pg.Port). Start PostgreSQL and retry."
}
Write-Host "[JobPilot] PostgreSQL reachable at $($pg.Host):$($pg.Port)."

if ($CheckOnly) {
    $st = Show-StatusReport $envMap
    if (-not $st.AllReady) {
        Write-Host '[JobPilot] NOT READY: Configuration is valid, but one or more live services failed health or authentication checks.'
        exit 2
    }
    Write-Host '[JobPilot] READY: Configuration valid and all services healthy and authenticated.'
    exit 0
}

$Started = New-Object System.Collections.Generic.List[object]

try {
    # 1. FastAPI AI service (:8000)
    if ($null -eq $existing8000) {
        Write-Host '[JobPilot] Starting FastAPI AI service on http://127.0.0.1:8000 ...'
        $aiEnv = @{
            'AI_SERVICE_API_KEY' = $aiKey
            'AI_SERVICE_MAX_RESUME_BYTES' = (Get-ConfigValue $envMap 'AI_SERVICE_MAX_RESUME_BYTES' '5242880')
        }
        $pAi = Start-ScopedProcess -FilePath 'python' `
            -ArgumentList @('-m','uvicorn','app.main:app','--host','127.0.0.1','--port','8000') `
            -WorkingDirectory $AiDir `
            -EnvOverrides $aiEnv
        $Started.Add(@{ Name = 'FastAPI'; Pid = $pAi.Id; Proc = $pAi })
        if (-not (Wait-HttpHealth 'http://127.0.0.1:8000/health' 30)) {
            throw 'FastAPI AI service failed to become healthy on port 8000 within 30s.'
        }
    } else {
        $h = Test-HttpOk 'http://127.0.0.1:8000/health'
        if (-not $h.Ok) {
            throw "Port 8000 is occupied by PID $($existing8000.Pid) ($($existing8000.Name)) which did not respond OK to /health. Stop it manually: Stop-Process -Id $($existing8000.Pid)"
        }
        $authCheck = Test-HttpOk 'http://127.0.0.1:8000/internal/v1/health/auth' 3 @{ 'X-Service-Key' = $aiKey }
        if (-not $authCheck.Ok) {
            throw "Port 8000 (PID $($existing8000.Pid)) is healthy but rejected the current AI_SERVICE_API_KEY (HTTP $($authCheck.StatusCode)). Stop PID $($existing8000.Pid) manually and re-run .\scripts\start-jobpilot.ps1 so both services share the same key."
        }
        Write-Host "[JobPilot] Reusing healthy, authenticated FastAPI service on port 8000 (PID $($existing8000.Pid))."
    }

    # Verify authenticated AI service check
    $aiAuthVerify = Test-HttpOk "$aiBaseUrl/internal/v1/health/auth" 3 @{ 'X-Service-Key' = $aiKey }
    if (-not $aiAuthVerify.Ok) {
        throw "FastAPI authenticated health check failed (HTTP $($aiAuthVerify.StatusCode)). Check AI_SERVICE_API_KEY."
    }

    # 2. Spring Boot backend (:8080)
    if ($null -eq $existing8080) {
        Write-Host '[JobPilot] Starting Spring Boot backend on http://localhost:8080 ...'
        $beEnv = @{}
        foreach ($k in $envMap.Keys) { $beEnv[$k] = $envMap[$k] }
        $beEnv['AI_SERVICE_API_KEY'] = $aiKey
        $beEnv['AI_SERVICE_BASE_URL'] = $aiBaseUrl
        $beEnv['GMAIL_ENABLED'] = $gmailEnabled
        $beEnv['GMAIL_DRY_RUN'] = $gmailDryRun
        $beEnv['GMAIL_VERIFICATION_ENABLED'] = $gmailVerifEnabled
        $beEnv['GMAIL_LOGIN_EMAIL_ENABLED'] = $gmailLoginEnabled
        $beEnv['GMAIL_JOB_ALERTS_ENABLED'] = $gmailJobAlertsEnabled

        $pBe = Start-ScopedProcess -FilePath 'mvn.cmd' `
            -ArgumentList @('spring-boot:run') `
            -WorkingDirectory $BackendDir `
            -EnvOverrides $beEnv
        $Started.Add(@{ Name = 'SpringBoot'; Pid = $pBe.Id; Proc = $pBe })
        if (-not (Wait-HttpHealth 'http://localhost:8080/api/v1/health' 120)) {
            throw 'Spring Boot backend failed to become healthy on port 8080 within 120s. Inspect the Spring Boot console window for startup errors.'
        }
    } else {
        $bh = Test-HttpOk 'http://localhost:8080/api/v1/health'
        if (-not $bh.Ok) {
            throw "Port 8080 is occupied by PID $($existing8080.Pid) ($($existing8080.Name)) which did not respond OK to /api/v1/health. Stop it manually: Stop-Process -Id $($existing8080.Pid)"
        }
        Write-Host "[JobPilot] Reusing healthy Spring Boot backend on port 8080 (PID $($existing8080.Pid))."
    }

    # 3. React Vite frontend (:5173) — ZERO backend secrets passed!
    if ($null -eq $existing5173) {
        Write-Host '[JobPilot] Starting React Vite frontend on http://localhost:5173 ...'
        $feEnv = @{
            'DB_PASSWORD' = ''
            'JWT_SECRET' = ''
            'AI_SERVICE_API_KEY' = ''
            'GMAIL_CLIENT_SECRET' = ''
            'GMAIL_REFRESH_TOKEN' = ''
        }
        $pFe = Start-ScopedProcess -FilePath 'npm.cmd' `
            -ArgumentList @('run','dev') `
            -WorkingDirectory $FrontendDir `
            -EnvOverrides $feEnv
        $Started.Add(@{ Name = 'Vite'; Pid = $pFe.Id; Proc = $pFe })
        if (-not (Wait-HttpHealth 'http://localhost:5173/' 45)) {
            throw 'Frontend dev server failed to become healthy on port 5173 within 45s.'
        }
    } else {
        $fh = Test-HttpOk 'http://localhost:5173/'
        if (-not $fh.Ok) {
            throw "Port 5173 is occupied by PID $($existing5173.Pid) ($($existing5173.Name)) which did not respond OK to /. Stop it manually: Stop-Process -Id $($existing5173.Pid)"
        }
        Write-Host "[JobPilot] Reusing healthy Vite frontend on port 5173 (PID $($existing5173.Pid))."
    }

    # Persist launcher-owned PIDs for controlled -Stop shutdown
    if ($Started.Count -gt 0) {
        $pidRecords = @($Started | ForEach-Object { @{ Name = $_.Name; Pid = $_.Pid } })
        $pidRecords | ConvertTo-Json | Set-Content -Path $PidFile -Encoding UTF8
    }

    Write-Host ''
    Write-Host '=== JobPilot AI READY ==='
    Write-Host '  Frontend   : http://localhost:5173'
    Write-Host '  Backend    : http://localhost:8080/api/v1/health'
    Write-Host '  AI Service : http://127.0.0.1:8000/health'
    Write-Host '  AI Auth    : VERIFIED (HTTP 200)'
    Write-Host "  Gmail      : enabled=$gmailEnabled, dryRun=$gmailDryRun, verif=$gmailVerifEnabled, login=$gmailLoginEnabled, jobAlerts=$gmailJobAlertsEnabled, credsConfigured=$credsPresent, allowlistConfigured=$allowlistSet"
    Write-Host ''
    Write-Host 'Status check : .\scripts\start-jobpilot.ps1 -Status'
    Write-Host 'Stop command : .\scripts\start-jobpilot.ps1 -Stop'
    Write-Host 'Press Ctrl+C to stop processes started by this launcher.'

    while ($true) { Start-Sleep -Seconds 2 }
} finally {
    foreach ($entry in $Started) {
        Stop-OwnedProcessTree -ProcessId ([int]$entry.Pid)
    }
    if ($Started.Count -gt 0 -and (Test-Path $PidFile)) {
        Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
    }
}
