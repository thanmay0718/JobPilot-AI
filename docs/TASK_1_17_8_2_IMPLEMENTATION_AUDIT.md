# Task 1.17.8.2 Implementation Audit — Resume Version Management & Ambiguous DST UI

**Status:** `DONE` (Implemented & Automated Suites Verified; Live Browser Screenshot Capture Pending Interactive Inspection)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V24` (added forward-only `V24__add_resume_version_management.sql`; `V1`–`V23` unchanged)  
**New Dependencies:** None

---

## 1. Key Deliverables
1. **Persistent Resume Collections & Versioning (`V24__add_resume_version_management.sql`):**
   - Added `resume_collections` (`next_version_number` monotonic counter) and extended `resumes` (`collection_id`, `display_name`, `version_number`, `change_notes`, `uq_resumes_collection_version`).
   - Backfilled existing resumes into independent collections without merging by filename.
2. **Backend APIs (`ResumeController.java`, `ResumeService.java`):**
   - `PATCH /api/v1/profile/resume/{id}/rename` (trims, rejects blank/>120 chars, preserves `file_name` & `storage_key`).
   - `POST /api/v1/profile/resume/{collectionId}/versions` (`PESSIMISTIC_WRITE` collection lock, monotonic version numbers never reused after deletion, never auto-replaces primary).
   - `GET /api/v1/profile/resume/{id}/versions` (newest first).
   - Hardened `PUT /api/v1/profile/resume/{id}/primary` with `PESSIMISTIC_WRITE` user-resume lock (`findAllByUserIdForUpdate`).
3. **Frontend Resume Manager (`ResumesPage.tsx`):**
   - Fixed **preview race condition** with monotonic `previewSeqRef` + strict `URL.revokeObjectURL` cleanup on close/switch/unmount.
   - Added **Rename Resume**, **Upload New Version**, and **Version History** timeline modals (with Preview, Download, and Restore as Primary confirmation).
4. **Ambiguous DST Selection UI (`InterviewsPage.tsx`):**
   - Switched from `zonedDateTimeInputToUtcIso` to `resolveZonedDateTimeInput(...)`.
   - Displays both UTC instants + offsets when `status === 'AMBIGUOUS'`, requires explicit selection before saving, uses the selected instant for conflict checks, blocks `NONEXISTENT` / `INVALID_TIMEZONE` times, and resets selections on date/timezone changes.

## 2. Fresh Verification Matrix
- **`node --experimental-strip-types --test`:** **`7/7 passed (345ms)`** (`UNIT TEST VERIFIED`)
- **`python -m pytest ai-service -v`:** **`17 passed in 2.11s`** (`UNIT TEST VERIFIED`)
- **`npm --prefix frontend run build`:** **`built in 3.37s`** — CSS `32.23 kB`, JS `475.59 kB` (`BUILD VERIFIED`)
- **`scripts/start-jobpilot.ps1 -CheckOnly`:** **`EXIT_CODE=0`** (`READY`, FastAPI `HTTP 200` authCheck) (`CONNECTED LOCAL VERIFIED`)
- **Backend Full Maven Suite (`mvn -f backend/pom.xml test`):** `213` tests (`209` passed, `2` failures in `DatabaseFoundationTest` expecting old count `22` instead of `23`, `0` errors, `2` skipped, `03:44 min`) — **followed by updating `DatabaseFoundationTest` to expect `23` (incl. `V24`) and re-running `mvn -f backend/pom.xml test -Dtest=DatabaseFoundationTest`: `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, `57.391s`)** (`INTEGRATION VERIFIED`)
- **Live Browser Screenshots & Real PostgreSQL V24 Live Restart:** `PENDING USER EXECUTION` (running backend process must be restarted to apply `V24` to live PostgreSQL)
