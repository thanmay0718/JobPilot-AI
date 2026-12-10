# Profile Completion & Onboarding Rules — PlacementPilot AI

This document defines the deterministic backend calculation implemented in `ProfileCompletionService` (**Task 1.5**).

---

## 1. Section Weights (Total = 100%)

| Section | Weight | Criteria | Required for Onboarding? |
| --- | --- | --- | --- |
| **Personal & Academic Info** | **30%** | `fullName` (5%), `phoneNumber` (5%), `collegeName` (5%), `degree` & `branch` (5%), `graduationYear` (5%), `academicScore` & `academicScoreType` (5%) | **Yes** (`fullName`, `phoneNumber`, `collegeName`, `degree`, `graduationYear`) |
| **Education History** | **15%** | At least 1 `educations` record | **Yes** |
| **Skills** | **20%** | At least 1 `user_skills` record | **Yes** |
| **Job Preferences** | **20%** | At least 1 `preferred_roles` (10%) and at least 1 `preferred_locations` (10%) | **Yes** |
| **Resume** | **15%** | At least 1 `resumes` record | **Yes** |
| **Work Experience** | **0%** | Optional for students and freshers | **No** |
| **Projects** | **0%** | Optional (encouraged) | **No** |

---

## 2. Onboarding Completion Policy

1. `PUT /api/v1/onboarding/complete` **never** trusts a client-submitted boolean. It recalculates completion from persisted PostgreSQL records.
2. Onboarding can be marked complete (`onboardingCompleted = true`, `onboardingCompletedAt = NOW()`) **only if** all required sections are satisfied (`missingRequiredFields` is empty).
3. If a candidate subsequently deletes a required record (e.g., their only `Education` or `Resume`), `ProfileCompletionService.recalculate(userId)` automatically sets `isProfileComplete = false` and resets `onboardingCompleted = false` (`onboardingCompletedAt = null`).
