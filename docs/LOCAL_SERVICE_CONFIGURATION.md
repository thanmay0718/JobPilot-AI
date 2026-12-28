# Local Service Configuration — JobPilot AI

## Overview
JobPilot AI runs three local services orchestrated by `scripts/start-jobpilot.ps1` (Windows PowerShell 5.1+ compatible):

| Service | Port | Health Endpoint | Auth Check |
| --- | --- | --- | --- |
| FastAPI AI Service | `8000` | `http://127.0.0.1:8000/health` | `GET /internal/v1/health/auth` (`X-Service-Key`) |
| Spring Boot Backend | `8080` | `http://localhost:8080/api/v1/health` | Bearer JWT |
| React Vite Frontend | `5173` | `http://localhost:5173/` | Proxies `/api` → `:8080` (zero backend secrets) |

## Safe Startup Commands (Windows PowerShell 5.1)
```powershell
# Start all services with validation and authenticated AI check
.\scripts\start-jobpilot.ps1

# Check running services, PostgreSQL TCP reachability, and AI auth without starting anything
.\scripts\start-jobpilot.ps1 -Status

# Stop only services started by the launcher
.\scripts\start-jobpilot.ps1 -Stop

# Validate config and status without launching processes
.\scripts\start-jobpilot.ps1 -CheckOnly
```

## Shared `AI_SERVICE_API_KEY`
- Configure a persistent random `AI_SERVICE_API_KEY` inside `backend/.env` (never commit `.env`).
- `scripts/start-jobpilot.ps1` reads `backend/.env` safely without printing secret values, detects duplicate keys, preserves any existing valid key, and passes the exact same `AI_SERVICE_API_KEY` to both FastAPI and Spring Boot.
- If port `8000` or `8080` is already running when `AI_SERVICE_API_KEY` is missing, the launcher refuses to generate a mismatched ephemeral key and prints actionable instructions.
- Backend secrets (`DB_PASSWORD`, `JWT_SECRET`, `AI_SERVICE_API_KEY`, Gmail OAuth credentials) are stripped from the Vite frontend process environment.

## Independent Gmail Delivery Controls (Safe Defaults)
All live delivery remains **disabled** by default:
```env
GMAIL_ENABLED=false
GMAIL_DRY_RUN=true
GMAIL_VERIFICATION_ENABLED=false
GMAIL_LOGIN_EMAIL_ENABLED=false
GMAIL_JOB_ALERTS_ENABLED=false
GMAIL_RECIPIENT_ALLOWLIST=
```

### Delivery Permission Matrix
| Email Type | Required Flags for Live Send | Allowlist Enforced? |
| --- | --- | --- |
| Verification Email | `GMAIL_VERIFICATION_ENABLED=true` AND `GMAIL_DRY_RUN=false` | Yes (fail-closed) |
| Login Security Email | `GMAIL_ENABLED=true` AND `GMAIL_LOGIN_EMAIL_ENABLED=true` AND `GMAIL_DRY_RUN=false` | Yes (fail-closed) |
| Job Alert Email | `GMAIL_ENABLED=true` AND `GMAIL_JOB_ALERTS_ENABLED=true` AND `GMAIL_DRY_RUN=false` | Yes (fail-closed) |

Disabled delivery types are skipped during worker selection so they never starve enabled delivery types.
