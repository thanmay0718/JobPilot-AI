# AI Service Troubleshooting — JobPilot AI

## Common Errors & Root Causes

### `AI_SERVICE_NOT_CONFIGURED`
- **Cause:** `AI_SERVICE_API_KEY` is blank or missing in the Spring Boot or FastAPI process environment.
- **Fix:** Add a persistent random `AI_SERVICE_API_KEY` to `backend/.env` and launch via `.\scripts\start-jobpilot.ps1`. Never disable `X-Service-Key` authentication.

### `AI_SERVICE_HTTP_403`
- **Cause:** FastAPI (`:8000`) and Spring Boot (`:8080`) were started with different `AI_SERVICE_API_KEY` values (often because an older FastAPI process remained on port `8000` when the launcher generated a temporary key).
- **Fix:** Run `.\scripts\start-jobpilot.ps1 -Status` to check `authCheck` and PID. Stop the outdated process manually (`Stop-Process -Id <PID>`), then run `.\scripts\start-jobpilot.ps1`.

### `AI_SERVICE_INVALID_URL`
- **Cause:** `AI_SERVICE_BASE_URL` is missing, malformed, or does not use `http://` or `https://`.
- **Fix:** Set `AI_SERVICE_BASE_URL=http://127.0.0.1:8000` in `backend/.env`.

### `AI_SERVICE_UNAVAILABLE` / `AI_SERVICE_TIMEOUT`
- **Cause:** FastAPI is not running on port `8000` or took longer than `AI_SERVICE_READ_TIMEOUT_MS` (`15000` ms).
- **Behavior:** Previously `PARSED` resumes remain `PARSED` during transient infrastructure failures instead of flipping to `FAILED`.

## Diagnostic Verification
```powershell
.\scripts\start-jobpilot.ps1 -Status
```
- Safe boolean indicators only: `serviceKeyConfigured` on `/health`, `authCheck` HTTP status on `/internal/v1/health/auth`. No keys are ever printed or logged.
