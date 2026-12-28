# Task 1.17.8.1 Completion Audit — Resume Intelligence & Stage A Hardening

**Status:** `DONE` (Stage A + Stage B Core Safeguards & Authenticated Preview; Full Automated Suites Verified)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V23` (zero schema changes)  
**New Dependencies:** None

---

## 1. Stage A — Remaining Corrections Fixed
1. **Combined Server-Side OR Search for `ApplicationPicker`:**
   - Added `q` parameter to `GET /api/v1/applications` (`ApplicationController.java`, `ApplicationTrackingService.java`) matching `snapshotCompanyName`, `snapshotJobTitle`, **or** `referenceNumber` with case-insensitive `LIKE`.
   - Updated `ApplicationPicker.tsx` to pass `q: debouncedQuery` instead of `company: debouncedQuery`.
   - Verified with **500 synthetic applications** in `ApplicationPickerOrSearchAndPrimaryResumeIntegrationTest`.
2. **Explicit Ambiguous DST Timezone Resolution:**
   - Added `resolveZonedDateTimeInput(localInput, timeZone)` in `interviewScheduleUtils.ts` probing surrounding offsets (`-14h`, `0h`, `+14h`) to distinguish `VALID`, `AMBIGUOUS`, `NONEXISTENT`, `INVALID_TIMEZONE`, and `INVALID_INPUT`.
   - Verified `2026-11-01T01:30 America/New_York` returns `status: 'AMBIGUOUS'` with both UTC instants: `2026-11-01T05:30:00.000Z` and `2026-11-01T06:30:00.000Z`.

## 2. Stage B — Resume Preview, Download & Primary Safeguards
- **Authenticated Binary Preview & Download:** Added `apiRequestBlob(path)` (`client.ts`, Bearer JWT + single-flight refresh, zero tokens in URLs) and `resumeApi.downloadBlob(id)` (`services.ts`). Implemented inline PDF preview modal and download fallback for DOCX in `ResumesPage.tsx`, strictly revoking temporary `URL.createObjectURL(...)` handles on close and unmount.
- **Primary Resume Confirmation Safeguards:** Replaced immediate `handleSetPrimary` click with an explicit confirmation modal showing current vs proposed primary, warning if unparsed/FAILED, and explaining that matches refresh while historical application snapshots remain intact.
- **Integration Test:** Added `ApplicationPickerOrSearchAndPrimaryResumeIntegrationTest` covering OR search over 500 apps + `ResumeService.setPrimary` idempotency, single-primary invariant, and cross-user `404` isolation.

## 3. Verification Matrix
- **`node --experimental-strip-types --test`:** **`7/7 passed (383ms)`** (`UNIT TEST VERIFIED`)
- **`python -m pytest ai-service -v`:** **`17 passed in 2.68s`** (`UNIT TEST VERIFIED`)
- **`npm --prefix frontend run build`:** **`built in 3.80s`** — CSS `32.23 kB`, JS `467.88 kB` (`BUILD VERIFIED`)
- **`scripts/start-jobpilot.ps1 -CheckOnly`:** **`EXIT_CODE=0`** (`READY`, FastAPI `HTTP 200` authCheck) (`CONNECTED LOCAL VERIFIED`)
- **Backend Maven Suite (`mvn -f backend/pom.xml test`):** **`Tests run: 211, Failures: 0, Errors: 0, Skipped: 2`** (`BUILD SUCCESS`, `01:53 min`, including 500-app OR search & primary-resume ownership/idempotency test) (`INTEGRATION VERIFIED`)
- **Live Browser Screenshots:** `PENDING USER EXECUTION`

## 4. Remaining Out-of-Scope / Future Items
- Persistent resume version lineage table (requires forward-only `V24` migration when approved).
- Interactive DOCX visual renderer (currently provides download fallback + extracted text in `Analysis & ATS` without third-party dependencies).
- Full cross-product career analytics dashboard (planned for Task 1.17.9).
