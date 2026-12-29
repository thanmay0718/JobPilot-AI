# Local, aggregate-only diagnostics. Never start workers or change application settings.
& {
    $ErrorActionPreference = 'Stop'
    $config = @{}
    foreach ($line in Get-Content -LiteralPath (Join-Path $PSScriptRoot '../backend/.env')) {
        if ($line -match '^\s*([A-Z_]+)\s*=(.*)$') {
            $key = $Matches[1]
            if ($config.ContainsKey($key)) { throw "Duplicate configuration key: $key" }
            $config[$key] = $Matches[2].Trim().Trim('"').Trim("'")
        }
    }
    Write-Host 'Local file flags and defaults (running process overrides may differ)'
    foreach ($key in 'DISCOVERY_SCHEDULER_ENABLED','AUTO_MATCHING_ENABLED','NOTIFICATIONS_ORCHESTRATION_ENABLED','GMAIL_ENABLED','GMAIL_JOB_ALERTS_ENABLED','GMAIL_DRY_RUN') {
        $value = $key -eq 'GMAIL_DRY_RUN'
        if ($config.ContainsKey($key) -and ![bool]::TryParse($config[$key], [ref]$value)) {
            throw "Invalid boolean for $key"
        }
        Write-Host "$key=$value"
    }
    if ($config.DB_URL -notmatch '^jdbc:postgresql://(localhost|127\.0\.0\.1):5432/placementpilot(\?.*)?$') {
        throw 'Expected the local placementpilot development database. No connection attempted.'
    }
    if (!$config.DB_USERNAME -or !$config.DB_PASSWORD) { throw 'Missing local database credentials.' }
    $client = Join-Path $env:ProgramFiles 'PostgreSQL\18\bin\psql.exe'
    if (!(Test-Path -LiteralPath $client)) { $client = (Get-Command psql.exe -CommandType Application).Source }
    $oldPassword = $env:PGPASSWORD
    $oldTimeout = $env:PGCONNECT_TIMEOUT
    try {
        $env:PGPASSWORD = $config.DB_PASSWORD
        $env:PGCONNECT_TIMEOUT = '5'
        & $client -X -w -q -P pager=off -x -v ON_ERROR_STOP=1 -h 127.0.0.1 -p 5432 -U $config.DB_USERNAME -d placementpilot -f (Join-Path $PSScriptRoot 'jobpilot-coverage.sql')
        if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL audit incomplete. Missing counts are unknown.' }
    } finally {
        $env:PGPASSWORD = $oldPassword
        $env:PGCONNECT_TIMEOUT = $oldTimeout
    }
}
