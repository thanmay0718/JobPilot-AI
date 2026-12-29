# Job-Specific Resume Analysis — JobPilot AI

Implemented in **Task 1.17.9.2** via `POST /api/v1/matches/jobs/{jobId}/analyze` (`MatchController.analyzeJob` → `JobMatchingService.analyzeJobWithResume`).

## Side-Effect-Free Guarantee
Unlike `POST /api/v1/matches/jobs/{jobId}` (which persists a versioned `job_matches` row and flips `is_latest`), `POST /api/v1/matches/jobs/{jobId}/analyze`:
- Executes read-only DB preparation using the exact requested `resumeId` owned by `@AuthenticationPrincipal CustomUserDetails`.
- Calls `aiMatchingClient.scoreMatch(...)` **strictly outside any DB transaction**.
- Returns `JobMatchAnalysisResponse` with `sideEffectFree = true`.
- **Never** persists `job_matches`, **never** alters `is_primary`, **never** marks existing matches stale, **never** creates notifications or email delivery logs, and **never** modifies application snapshots.

## Verification
Covered by `SideEffectFreeResumeAnalysisIntegrationTest`:
- Verifies zero row changes in `job_matches`, `notifications`, and `notification_delivery_logs`.
- Verifies primary resume remains unchanged.
- Verifies cross-user `resumeId` access returns `404 Not Found`.
