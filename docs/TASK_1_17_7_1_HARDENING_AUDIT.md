# Task 1.17.7.1 Hardening Audit — Interview Management & Calendar Intelligence

**Status:** `DONE` (Implemented & Automated Suites Verified; Live Browser Screenshot Capture Pending Interactive Inspection)  
**Date:** 2026-12-28  
**Flyway Migrations:** `V1`–`V23` (zero schema changes)  
**New Dependencies:** None

---

## 1. Confirmed Defects & Fixes

1. **Past Interviews Counted as Upcoming:**
   - Added deterministic clock-based `classifyRoundTiming(...)` (`interviewScheduleUtils.ts`) separating `UPCOMING`, `STARTING_SOON`, `IN_PROGRESS`, `PAST_AWAITING_UPDATE`, `COMPLETED`, `CANCELLED`, and `UNSCHEDULED`. Auto-refreshes every 60s.
2. **Missing Reschedule / Edit / Cancel Flows:**
   - Completed `Reschedule` (previous vs proposed schedule, updates existing round in-place — zero duplicates) and `Cancel` (explicit confirmation modal, removes from upcoming counts, retains history).
3. **No Scheduling Conflict Detection:**
   - Added interval-overlap `detectScheduleConflicts(...)` (`proposedStart < existingEnd && proposedEnd > existingStart`; back-to-back allowed, cancelled & self ignored, no fabricated durations) with explicit overlap confirmation checkbox.
4. **Incomplete Calendar & Timezone Conversions:**
   - Upgraded `Calendar` tab to **Month**, **Week**, and **Agenda** (`Today`, `Tomorrow`, `Upcoming`, `Past · awaiting update`) views with event-type filters and IANA timezone helpers (`formatDateKeyInTimezone`, `isoToDateTimeLocalInput`, `zonedDateTimeInputToUtcIso`).
5. **Hardcoded `size: 100` Application Selector:**
   - Created reusable debounced, server-side paginated `ApplicationPicker.tsx` supporting 500+ applications while preserving the selected option across pages.
6. **Interview Feedback & Form Draft Leakage:**
   - Every modal (`Schedule/Reschedule`, `Complete/Feedback`, `Recruiter`, `Offer`, `Cancel`, `Offer Decision`) strictly initializes and clears state per target record and on close/cancel.
7. **Unconfirmed Offer Accept/Decline:**
   - Added explicit confirmation modal (*"Have you already accepted/declined this offer with the employer?"* / *"No message will be sent to the employer."*).

8. **Backend Enum Alignment Bug (Caught by Integration Test):**
   - `InterviewsPage.tsx` and `interviewScheduleUtils.ts` previously sent `TECHNICAL_1`/`CODING_TEST`/`VIDEO`/`ONSITE`, which did not match backend `InterviewRoundType` (`ONLINE_ASSESSMENT`, `CODING_ASSESSMENT`, `APTITUDE_ASSESSMENT`, `TECHNICAL_INTERVIEW`, `MACHINE_CODING`, `SYSTEM_DESIGN`, `MANAGERIAL_INTERVIEW`, `HR_INTERVIEW`, `OTHER`) or `InterviewMode` (`ONLINE`, `OFFLINE`, `TELEPHONE`). Fixed across all files.

## 2. Fresh Verification Matrix
- **`scripts/start-jobpilot.ps1 -CheckOnly`:** **`EXIT_CODE=0`** (`READY`, FastAPI `HTTP 200` authCheck) (`CONNECTED LOCAL VERIFIED`)
- **Frontend Unit Tests (`node --test frontend/tests/interviewScheduleUtils.test.mjs`):** **`3/3 passed (378ms)`** (`UNIT TEST VERIFIED`)
- **AI Service (`python -m pytest ai-service -v`):** **`17 passed in 3.85s`** (`UNIT TEST VERIFIED`)
- **Frontend Build (`npm --prefix frontend run build`):** **`built in 4.76s`** — CSS `32.23 kB`, JS `443.63 kB` (`BUILD VERIFIED`)
- **Backend Maven Suite (`mvn -f backend/pom.xml test`):** **`Tests run: 209, Failures: 0, Errors: 0, Skipped: 2`** (`BUILD SUCCESS`, `03:56 min`) (`INTEGRATION VERIFIED`)
- **Interactive Browser Screenshots:** `PENDING USER EXECUTION`
