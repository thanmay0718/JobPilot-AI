<#
.SYNOPSIS
    Starts JobPilot AI local services (FastAPI AI service, Spring Boot backend, React Vite frontend).
.DESCRIPTION
    Windows PowerShell 5.1-compatible single-command launcher.
    - Safely parses backend/.env without executing it or printing secret values.
    - Preserves existing JWT_SECRET and DB_* values.
    - Shares AI_SERVICE_API_KEY between FastAPI (:8000) and Spring Boot (:8080).
    - Keeps real Gmail delivery disabled by default (GMAIL_ENABLED=false, GMAIL_DRY_RUN=true).
#>
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$RepoRoot = Split-Path -Parent $PSScriptRoot
$BackendEnv = Join-Path $RepoRoot 'backend\.env'
$AiDir = Join-Path $RepoRoot 'ai-service'
$FrontendDir = Join-Path $RepoRoot 'frontend'

function Import-EnvFileSafely([string]$Path) {
    if (-not (Test-Path $Path)) { return }
    Get-Content $Path | ForEach-Object {
        $line = $_.Trim()
        if ($line -eq '' -or $line.StartsWith('#')) { return }
        if ($line -match '^([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
            $k = $Matches[1]
            $v = $Matches[2].Trim()
            if (($v.StartsWith('"') -and $v.EndsWith('"')) -or ($v.StartsWith("'") -and $v.EndsWith("'"))) {
                $v = $v.Substring(1, $v.Length - 2)
            }
            [Environment]::SetEnvironmentVariable($k, $v, 'Process')
        }
    }
}

function Test-PortOpen([int]$Port) {
    $conn = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
    return $null -ne $conn
}

function Wait-HttpHealth([string]$Url, [int]$TimeoutSeconds = 60) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        try {
            $r = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 2
            if ($r.StatusCode -eq 200) { return $true }
        } catch {}
        Start-Sleep -Milliseconds 600
    }
    return $false
}

Import-EnvFileSafely $BackendEnv

if ([string]::IsNullOrWhiteSpace($env:JWT_SECRET)) {
    throw 'JWT_SECRET is missing. Configure JWT_SECRET in backend/.env before starting.'
}
if ([string]::IsNullOrWhiteSpace($env:DB_URL) -or [string]::IsNullOrWhiteSpace($env:DB_USERNAME)) {
    throw 'DB_URL or DB_USERNAME is missing. Configure PostgreSQL settings in backend/.env.'
}

if ([string]::IsNullOrWhiteSpace($env:AI_SERVICE_API_KEY)) {
    $bytes = New-Object byte[] 24
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $env:AI_SERVICE_API_KEY = [Convert]::ToBase64String($bytes)
    Write-Host '[JobPilot] Generated ephemeral shared AI_SERVICE_API_KEY for this session.'
}
if ([string]::IsNullOrWhiteSpace($env:AI_SERVICE_BASE_URL)) {
    $env:AI_SERVICE_BASE_URL = 'http://127.0.0.1:8000'
}

# Safe email defaults unless explicitly overridden in environment.
if ([string]::IsNullOrWhiteSpace($env:GMAIL_ENABLED)) { $env:GMAIL_ENABLED = 'false' }
if ([string]::IsNullOrWhiteSpace($env:GMAIL_DRY_RUN)) { $env:GMAIL_DRY_RUN = 'true' }

$Started = @()

try {
    if (-not (Test-PortOpen 8000)) {
        Write-Host '[JobPilot] Starting FastAPI AI service on http://127.0.0.1:8000 ...'
        $pAi = Start-Process -FilePath 'python' -ArgumentList '-m','uvicorn','app.main:app','--host','127.0.0.1','--port','8000' -WorkingDirectory $AiDir -PassThru
        $Started += $pAi
        if (-not (Wait-HttpHealth 'http://127.0.0.1:8000/health' 30)) {
            throw 'FastAPI AI service failed to become healthy on port 8000.'
        }
    } else {
        Write-Host '[JobPilot] Port 8000 already in use; leaving existing service running.'
    }

    if (-not (Test-PortOpen 8080)) {
        Write-Host '[JobPilot] Starting Spring Boot backend on http://localhost:8080 ...'
        $pBe = Start-Process -FilePath 'mvn' -ArgumentList 'spring-boot:run' -WorkingDirectory (Join-Path $RepoRoot 'backend') -PassThru
        $Started += $pBe
        if (-not (Wait-HttpHealth 'http://localhost:8080/api/v1/health' 90)) {
            throw 'Spring Boot backend failed to become healthy on port 8080.'
        }
    } else {
        Write-Host '[JobPilot] Port 8080 already in use; leaving existing service running.'
    }

    if (-not (Test-PortOpen 5173)) {
        Write-Host '[JobPilot] Starting React Vite frontend on http://localhost:5173 ...'
        # Do not pass backend secrets to the frontend process.
        $pFe = Start-Process -FilePath 'npm.cmd' -ArgumentList 'run','dev' -WorkingDirectory $FrontendDir -PassThru
        $Started += $pFe
        if (-not (Wait-HttpHealth 'http://localhost:5173/' 30)) {
            throw 'Frontend dev server failed to become healthy on port 5173.'
        }
    } else {
        Write-Host '[JobPilot] Port 5173 already in use; leaving existing service running.'
    }

    $credsPresent = (-not [string]::IsNullOrWhiteSpace($env:GMAIL_CLIENT_ID)) -and
                    (-not [string]::IsNullOrWhiteSpace($env:GMAIL_CLIENT_SECRET)) -and
                    (-not [string]::IsNullOrWhiteSpace($env:GMAIL_REFRESH_TOKEN)) -and
                    (-not [string]::IsNullOrWhiteSpace($env:GMAIL_SENDER_ADDRESS))
    $allowlistSet = -not [string]::IsNullOrWhiteSpace($env:GMAIL_RECIPIENT_ALLOWLIST)
    Write-Host ''
    Write-Host 'JobPilot AI is ready:'
    Write-Host '  Frontend : http://localhost:5173'
    Write-Host '  Backend  : http://localhost:8080/api/v1/health'
    Write-Host '  AI API   : http://127.0.0.1:8000/health'
    Write-Host "  Gmail    : enabled=$($env:GMAIL_ENABLED), dryRun=$($env:GMAIL_DRY_RUN), credsConfigured=$credsPresent, allowlistConfigured=$allowlistSet"
    Write-Host ''
    Write-Host 'Press Ctrl+C to stop processes started by this script.'
    while ($true) { Start-Sleep -Seconds 2 }
} finally {
    foreach ($proc in $Started) {
        if ($proc -and -not $proc.HasExited) {
            Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
        }
    }
}
