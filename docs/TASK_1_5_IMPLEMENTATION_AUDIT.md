# Task 1.5 Pre-Implementation Audit — Candidate Profile & Onboarding APIs

**Date**: 2026-12-10  
**Scope**: Audit of existing entities, repositories, storage, security, and migrations (`V1`–`V13`) prior to implementing Task 1.5.

---

## 1. Audit Summary

| Feature Area | Existing Implementation | Missing Functionality | Required Changes | Migration Needed? |
| --- | --- | --- | --- | --- |
| **Candidate Profile (`user_profiles`)** | `UserProfile` entity + `UserProfileRepository`; created during `/api/v1/auth/register` with `fullName` & `experienceLevel` | `GET /api/v1/profile`, `PUT /api/v1/profile`, `current_city`, `current_state`, `current_country`, `onboarding_completed`, `onboarding_completed_at` | Add profile service, DTOs, `ProfileController`, and missing columns in `V14` | **Yes (`V14`)** |
| **Education (`educations`)** | `Education` entity + `EducationRepository` (`findByUserIdOrderByEndDateDesc`) | CRUD endpoints (`/api/v1/profile/education`), ownership-scoped queries, `description` field | Add `findByIdAndUserId`, service, DTOs, controller, and `description` column in `V14` | **Yes (`V14`)** |
| **Work Experience (`work_experiences`)** | `WorkExperience` entity + `WorkExperienceRepository` (`findByUserIdOrderByStartDateDesc`) | CRUD endpoints (`/api/v1/profile/experience`), ownership-scoped queries, date validation | Add `findByIdAndUserId`, service, DTOs, controller | No |
| **Projects (`projects`)** | `Project` entity + `ProjectRepository` (`findByUserIdOrderByCreatedAtDesc`) | CRUD endpoints (`/api/v1/profile/projects`), ownership-scoped queries, `is_current` flag | Add `findByIdAndUserId`, service, DTOs, controller, and `is_current` in `V14` | **Yes (`V14`)** |
| **Skills (`skills`, `user_skills`)** | `Skill` & `UserSkill` entities + repositories; normalized `normalized_name` | CRUD endpoints (`/api/v1/profile/skills`), case-insensitive skill resolution, duplicate prevention | Add `findByIdAndUserId`, `findByUserIdWithSkill`, service, DTOs, controller | No |
| **Resume (`resumes`)** | `Resume` entity, `ResumeRepository`, `ResumeStorageService`, `LocalResumeStorageService` | Upload/list/download/delete endpoints (`/api/v1/profile/resume`), magic-byte content validation, max size config, rollback file cleanup | Add `findByIdAndUserId`, `ResumeService`, `ResumeController`, `app.resume.*` properties | No |
| **Job Preferences (`job_preferences`, `preferred_locations`, `preferred_roles`)** | All 3 entities + repositories exist | `GET`/`PUT /api/v1/profile/preferences`, salary validation, normalized non-duplicate roles/locations | Add `PreferenceService`, DTOs, `PreferenceController`, transactional replace/upsert | No |
| **Onboarding & Completion** | `profile_completion_pct` and `is_profile_complete` on `user_profiles` | `ProfileCompletionService`, `GET /api/v1/onboarding/status`, `PUT /api/v1/onboarding/complete`, explicit `onboarding_completed` persistence | Add `ProfileCompletionService`, `OnboardingController`, and `onboarding_completed*` columns in `V14` | **Yes (`V14`)** |
| **Security & Error Handling** | `JwtAuthenticationFilter`, `CustomUserDetails`, `GlobalExceptionHandler` | `ResourceNotFoundException` (404), `BusinessValidationException` (400), `FileStorageException` | Extend `GlobalExceptionHandler` with 404/400 handlers; all APIs derive `userId` strictly from `@AuthenticationPrincipal CustomUserDetails` | No |

---

## 2. Migration Justification (`V14__add_profile_onboarding_and_detail_fields.sql`)

Migrations `V1`–`V13` are untouched. A single forward-only migration `V14` is required to add:
1. `user_profiles.current_city`, `current_state`, `current_country` — candidate location context requested in Task 1.5.
2. `user_profiles.onboarding_completed` (`BOOLEAN NOT NULL DEFAULT FALSE`) and `user_profiles.onboarding_completed_at` (`TIMESTAMP WITH TIME ZONE NULL`) — explicit persisted onboarding completion state separate from `is_profile_complete`.
3. `educations.description` (`TEXT NULL`) and `projects.is_current` (`BOOLEAN NOT NULL DEFAULT FALSE`) — requested education/project fields missing from `V3`.
