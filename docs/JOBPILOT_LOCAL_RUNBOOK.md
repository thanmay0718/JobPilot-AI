# JobPilot AI — Local Windows PowerShell Runbook

> All commands use actual verified repository paths, ports, and environment variables. Never commit secrets or paste credentials into chat.

## 1. Prerequisites Verification
```powershell
java -version        # Java 21 required
mvn -v               # Maven 3.9+
python --version     # Python 3.10+
Get-Service -Name '*postgres*'
```

## 2. Start the Python FastAPI AI Service (Terminal 1)
```powershell
cd C:\Users\bunny\JobPilot-AI
$env:AI_SERVICE_API_KEY = "local-dev-key-change-me"
python -m uvicorn app.main:app --app-dir ai-service --host 127.0.0.1 --port 8000
```
Verify health:
```powershell
Invoke-RestMethod http://127.0.0.1:8000/health
# Expected: {"status":"ok"}
```

## 3. Start the Spring Boot Backend (Terminal 2)
```powershell
cd C:\Users\bunny\JobPilot-AI
Get-Content backend/.env | ForEach-Object {
    if ($_ -match '^\s*([^#=]+)=(.*)$') {
        [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim(), 'Process')
    }
}
$env:AI_SERVICE_BASE_URL = "http://127.0.0.1:8000"
$env:AI_SERVICE_API_KEY  = "local-dev-key-change-me"
$env:GMAIL_ENABLED       = "false"
$env:GMAIL_DRY_RUN       = "true"

mvn -f backend/pom.xml spring-boot:run
```
Verify health:
```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
# Expected: status = UP, db = UP
```
Swagger UI: `http://localhost:8080/swagger-ui.html`

## 4. Enable Automation Flags (Optional Local Dev)
```powershell
$env:DISCOVERY_SCHEDULER_ENABLED         = "true"
$env:AUTO_MATCHING_ENABLED               = "true"
$env:NOTIFICATIONS_ORCHESTRATION_ENABLED = "true"
$env:GMAIL_ENABLED                       = "true"
$env:GMAIL_DRY_RUN                       = "true"  # Keep true for safe dry-run
```

## 5. Run Automated Verification Suites
```powershell
# Backend (H2 MODE=PostgreSQL)
mvn -f backend/pom.xml test

# AI Service
python -m pytest -v

# Offline Gmail Queue Smoke Test
$env:GMAIL_ENABLED = 'false'; $env:GMAIL_DRY_RUN = 'true'
mvn -o -f backend/pom.xml "-Dtest=GmailQueueSmokeTest" test
```

## 6. Controlled One-Time Live Gmail Queue Smoke Test
Follow the exact masked-prompt procedure in [GMAIL_QUEUE_SMOKE.md](GMAIL_QUEUE_SMOKE.md) Section 2. Never enable unrestricted live Gmail delivery during development.

## 7. Shutdown
Press `Ctrl+C` in both terminals. Remove any local temporary env vars by closing the PowerShell window.
