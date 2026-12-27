# Task 1.16 Implementation Audit — Application Tracking & Career Management

**Status:** `DONE`  
**Date:** 2026-12-27  
**Flyway Version:** `V22` (forward-only; `V1`–`V21` untouched)  
**New Dependencies:** None

---

## 1. Prerequisite Notification Concurrency Correction

- **File:** [NotificationOrchestrationService.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/notification/service/NotificationOrchestrationService.java)
- **Defect confirmed:** In `tryRecoverExistingNotification(...)`, if a worker concurrently claimed a `PENDING` delivery between the read and `tryRecoverUnsentDelivery(...)`, the conditional update returned `0`, yet previously the method could still proceed to overwrite the notification payload.
- **Fix implemented:** Passed `TransactionStatus txStatus` into `tryRecoverExistingNotification(...)`, tracked `attemptedRecoveries` and `recoveredDeliveries`, and called `txStatus.setRollbackOnly()` + returned `ALREADY_NOTIFIED` whenever any `tryRecoverUnsentDelivery(...)` returns `0` or when `!deliveries.isEmpty()` and none were safely recovered. Pure in-app notifications (`deliveries.isEmpty()`) continue to refresh safely.
- **Regression tests added in** [NotificationRecoveryIntegrationTest.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/test/java/com/placementpilot/backend/notification/NotificationRecoveryIntegrationTest.java):
  - `concurrentRecoveryAndClaimNeverOverwritesClaimedPayload` (2-thread `CountDownLatch` race between `tryClaimDelivery` and `processMatch`)
  - `pureInAppNotificationStillRefreshesSafelyOnNewQualifiedMatch`

---

## 2. Application Tracking Implementation

### Database Migration
- [V22__add_application_tracking_lifecycle_and_career_tables.sql](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/resources/db/migration/V22__add_application_tracking_lifecycle_and_career_tables.sql)
  - Extended `applications` with `resume_id` FK (`ON DELETE SET NULL`), `application_source`, `reference_number`, `follow_up_date`, `rejection_reason`, `withdrawal_reason`, and historical snapshot columns (`snapshot_job_title`, `snapshot_company_name`, `snapshot_location`, `snapshot_match_score`, `snapshot_matched_skills`, `snapshot_missing_skills`, `snapshot_resume_name`).
  - Expanded `chk_applications_status` and `chk_application_events_to_status` to all 13 statuses.
  - Added `idx_applications_user_updated` and `idx_applications_user_applied`.
  - Created `saved_jobs` (`uq_saved_jobs_user_job`), `application_interview_rounds`, `application_recruiters` (`uq_app_recruiters_app`), and `application_offers` (`uq_app_offers_app`).

### Backend Components
- **Entities/Enums:** `ApplicationStatus`, `Application`, `SavedJob`, `InterviewRoundType`, `InterviewRoundStatus`, `InterviewMode`, `OfferDecision`, `ApplicationInterviewRound`, `ApplicationRecruiter`, `ApplicationOffer`
- **Repositories:** `ApplicationRepository`, `ApplicationEventRepository`, `SavedJobRepository`, `ApplicationInterviewRoundRepository`, `ApplicationRecruiterRepository`, `ApplicationOfferRepository`
- **Services:** `ApplicationLifecyclePolicy`, `SavedJobService`, `ApplicationTrackingService`, `ApplicationStatisticsService`
- **Controllers:** [SavedJobController.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/application/controller/SavedJobController.java) (`/api/v1/saved-jobs`), [ApplicationController.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/application/controller/ApplicationController.java) (`/api/v1/applications/**`)
- **DTOs:** [ApplicationDtos.java](file:///c:/Users/bunny/JobPilot-AI/backend/src/main/java/com/placementpilot/backend/application/dto/ApplicationDtos.java)

---

## 3. Verification Evidence

### AI Service (`pytest`)
- Command: `python -m pytest -v` (in `ai-service/`)
- Result: **`17 passed in 4.17s`**

### Backend Maven Suite (H2 `MODE=PostgreSQL`)
- Command: `mvn -f backend/pom.xml test`
- Result: **`Tests run: 199, Failures: 0, Errors: 0, Skipped: 2`** (`BUILD SUCCESS`, `03:44 min`)
- Note: The 2 skipped tests are the pre-existing opt-in live Gmail self-send tests.
- New tests included (+9 over Task 1.15.2 baseline of `190`):
  - `ApplicationLifecyclePolicyTest` (`5` tests)
  - `ApplicationTrackingIntegrationTest` (`2` tests — full journey, snapshots, bookmark decoupling, interview rounds, recruiter, offer auto-transition, history, analytics, cross-user `404`, unauthenticated `401`, invalid URL/transition `400`, duplicate `409`, safe zeroed stats)
  - `NotificationRecoveryIntegrationTest` (`+2` new tests — concurrent recovery vs claim, pure in-app refresh)
- `DatabaseFoundationTest` updated to assert `21` applied H2 migrations (`V1`–`V22`, excluding PostgreSQL-only `V12`).

### Live PostgreSQL 18.3 Verification
- Packaged `backend/target/backend-0.1.0-SNAPSHOT.jar` with `mvn -f backend/pom.xml package -DskipTests`.
- Started with all schedulers disabled, `GMAIL_ENABLED=false`, `GMAIL_DRY_RUN=true`.
- Observed logs:
  - `Successfully validated 22 migrations (execution time 00:00.189s)`
  - `Migrating schema "public" to version "22 - add application tracking lifecycle and career tables"`
  - `Successfully applied 1 migration to schema "public", now at version v22 (execution time 00:00.479s)`
  - Second startup: `Current version of schema "public": 22`, `Schema "public" is up to date. No migration necessary.`
  - `Initialized JPA EntityManagerFactory for persistence unit 'default'` (Hibernate validation passed)
  - `Tomcat started on port 18080 (http)` / `Started PlacementPilotBackendApplication in 35.542 seconds`
  - Note: Temporary verification log files were deleted; the PowerShell health poll loop finished right as `DispatcherServlet` completed initialization at `35.5s`+`~10s`.

---

## 4. Scope & Safety Compliance

- `V1`–`V21` untouched.
- Zero new dependencies added.
- Zero real Gmail credentials accessed or emails sent.
- Zero commits or pushes performed.
- No Task 1.17 work started.
