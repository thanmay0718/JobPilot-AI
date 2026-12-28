# Connected Browser Verification — Task 1.17.6.1

## Current Live Environment Blocker
`.\scripts\start-jobpilot.ps1 -CheckOnly` verified:
- PostgreSQL: `reachable=True (localhost:5432)`
- AI Service (`:8000`): `listening=True, pid=30940, health=True, authCheck=False (HTTP 503)`
- Backend API (`:8080`): `listening=True, pid=29468, health=True`
- Frontend UI (`:5173`): `listening=True, pid=33596, health=True`
- Exit Code: **`2`** (`NOT READY`)

Because existing user-managed processes (`30940`, `29468`) were **not** terminated without explicit authorization, live authenticated FastAPI resume parsing & matching through the running browser stack remains **`PENDING USER EXECUTION`**.

## Owner Steps to Complete Live Connected Walkthrough
```powershell
Stop-Process -Id 30940,29468
.\scripts\start-jobpilot.ps1
```
Once `=== JobPilot AI READY ===` appears (`AI Auth: VERIFIED (HTTP 200)`), run:
1. Open `http://localhost:5173` and verify registration/login + onboarding.
2. Upload & parse a synthetic PDF/DOCX resume on `/onboarding/resume`.
3. Verify Discover Jobs, Recommended Jobs, Saved Jobs, and Applications synchronization across reloads.
4. Confirm desktop (`1440×900`) and mobile (`390×844`) layouts have zero horizontal overflow and zero console errors.
