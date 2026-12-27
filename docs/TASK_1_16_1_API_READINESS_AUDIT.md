# Task 1.16.1 Audit — Application Tracking Corrections & Frontend API Readiness

**Status:** `DONE`  
**Date:** 2026-12-27  
**Flyway Version:** `V22` (no schema changes; `V1`–`V22` untouched)  
**New Dependencies:** None

---

## 1. Confirmed Defects & Implemented Fixes

### A. Historical Resume & Match Snapshots (`ApplicationTrackingService`)
1. **Stale match carried across resumes on submit:** `markApplied(...)` changed `resume` without re-resolving `jobMatch` and skill snapshots.
   - *Fix:* Added shared `applySubmissionSnapshotAndMetadata(...)` and `resolveMatchForResume(...)` called by **both** `markApplied(...)` and `transitionStatus(..., SUBMITTED)`. Unavailable matching evidence is explicitly set to `null` (unknown) rather than retaining an unrelated resume's score.
2. **Silent mutation after submission:** `updateMetadata(...)` allowed changing `resumeId` on already-submitted applications.
   - *Fix:* Rejected with `400 Bad Request` when `appliedAt != null`; changes require an explicit audited `correction: true` transition with a non-blank comment.
3. **Cross-resume match mismatch:** `resolveOwnedMatch(...)` did not verify the match corresponded to the selected resume.
   - *Fix:* Enforced `userId`, `jobId`, and `resumeId` consistency.

### B. Application Analytics (`ApplicationStatisticsService`, Repositories)
1. **Inferred skipped stages:** `everShortlisted` and `everInterviewed` previously counted downstream statuses (`OFFER`, `ASSESSMENT`, etc.).
   - *Fix:* Count **only** distinct submitted applications explicitly reaching `SHORTLISTED` or `INTERVIEW` via `countDistinctSubmittedApplicationsEverReached(...)` (`appliedAt IS NOT NULL`).
2. **Inconsistent submitted denominator:** `totalSubmitted` used event history while `averageMatchScore` and period counts used `appliedAt IS NOT NULL`.
   - *Fix:* Unified on `applicationRepository.countByUserIdAndAppliedAtIsNotNull(userId)`.
3. **Undecided offers in acceptance denominator:** `offerAcceptanceRate` previously divided by `everOffered`.
   - *Fix:* Changed denominator to `offersAccepted + offersDeclined` (undecided `OFFER` records excluded).
4. **Assessments & follow-ups:** `assessmentsPending` now counts `SCHEDULED`/`RESCHEDULED` assessment rounds (`ONLINE_ASSESSMENT`, `CODING_ASSESSMENT`, `APTITUDE_ASSESSMENT`), and added `upcomingFollowUps` (non-terminal `followUpDate >= today` in user timezone).

### C. Search, Filtering & Sorting (`ApplicationController`, `ApplicationTrackingService`)
- Extended `GET /api/v1/applications` with: `company`, `jobTitle`, `status`, `location`, `appliedFrom`, `appliedTo`, `minMatchScore`, `maxMatchScore`, `resumeId`, `employmentType`, `workMode`, `hasUpcomingInterviews`, `hasPendingFollowUp`.
- Enforced `max 120` char text filters, range validation (`appliedFrom <= appliedTo`, `minMatchScore <= maxMatchScore`), bounded pagination (`size <= 100`), deterministic secondary sort by `id`, and validated sort field whitelist.
- Used JPA `EXISTS` subquery for `hasUpcomingInterviews` to guarantee zero duplicate rows and accurate pagination totals.

---

## 2. Frontend API Readiness Findings

Full contract documented in [FRONTEND_API_CONTRACT.md](FRONTEND_API_CONTRACT.md) covering all `21` implemented Spring Boot controllers.

- **Missing / Deferred for Task 1.17.1:**
  1. **CORS configuration** is not yet present in `SecurityConfig.java` (use Vite dev proxy or add an explicit allowlist via `app.cors.allowed-origins` — never wildcard `*` with credentials).
  2. **Public candidate company endpoint** (`/api/v1/companies`) does not exist yet (companies are currently embedded inside job responses and admin endpoints).

---

## 3. Verification Results

- **AI Service (`pytest`):** `python -m pytest -v` → **`17 passed in 3.34s`**
- **Backend Maven Suite (H2 `MODE=PostgreSQL`):** `mvn -f backend/pom.xml test` → **`Tests run: 202, Failures: 0, Errors: 0, Skipped: 2`** (`BUILD SUCCESS`, `03:52 min`)
  - New test class: [ApplicationTrackingCorrectionsAndFilteringIntegrationTest.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/test/java/com/placementpilot/backend/application/ApplicationTrackingCorrectionsAndFilteringIntegrationTest.java) (`3` tests verifying snapshot re-resolution/lock, direct-offer & undecided-offer analytics, and combined filtering/sorting/validation without duplicates).
  - The 2 skipped tests remain the pre-existing opt-in live Gmail self-send tests.

---

## 4. Scope & Safety Compliance

- `V1`–`V22` migrations unchanged.
- Zero new dependencies added.
- Zero real emails sent / no credentials accessed.
- No frontend code implemented; no Task 1.17 started.
- No commits or pushes performed.
