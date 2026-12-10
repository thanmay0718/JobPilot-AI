# Database Design — PlacementPilot AI

> [!NOTE]
> This document defines the planned conceptual entities and relationships for PostgreSQL. SQL schemas and migration scripts will be implemented in a later phase.

---

## 1. Design Principles

- **Single Owner**: Only `backend/` (Spring Boot) reads from and writes to PostgreSQL.
- **Auditability**: All user approval actions and notification deliveries are immutably logged with timestamps.
- **Idempotency**: Job ingestion uses natural/external keys (`company_id` + `external_job_id` or `apply_url` hash) to prevent duplicate postings.
- **Normalization**: Core entities are normalized; semi-structured attributes (e.g., extracted skills, match rationale) may use PostgreSQL `JSONB` where appropriate.

---

## 2. Planned Core Entities

| Entity | Description | Key Attributes (Planned) |
| --- | --- | --- |
| `users` | Registered platform accounts | `id`, `email`, `password_hash`, `phone_number`, `role`, `is_active`, `created_at` |
| `candidate_profiles` | Job seeker profile & preferences | `id`, `user_id` (FK), `full_name`, `target_roles`, `experience_years`, `skills`, `preferred_locations`, `min_match_score`, `resume_url` |
| `companies` | Target companies (500+ list) | `id`, `name`, `domain`, `career_page_url`, `ats_type`, `tier`, `is_active`, `last_crawled_at` |
| `job_postings` | Normalized discovered jobs | `id`, `company_id` (FK), `external_job_id`, `title`, `role_category`, `location`, `experience_min`, `experience_max`, `description`, `apply_url`, `posted_at`, `discovered_at`, `status` |
| `job_matches` | AI-computed candidate-job fit | `id`, `candidate_id` (FK), `job_id` (FK), `match_score`, `matched_skills`, `missing_skills`, `rationale`, `computed_at` |
| `applications` | Human-in-the-loop application lifecycle | `id`, `candidate_id` (FK), `job_id` (FK), `match_id` (FK), `status`, `user_approved_at`, `submitted_at`, `notes` |
| `notification_preferences` | Channel settings per user | `id`, `user_id` (FK), `gmail_enabled`, `whatsapp_enabled`, `digest_mode`, `quiet_hours_start`, `quiet_hours_end` |
| `notification_logs` | Delivery audit trail | `id`, `user_id` (FK), `job_match_id` (FK), `channel` (`GMAIL`/`WHATSAPP`), `status`, `provider_message_id`, `sent_at`, `error_message` |

---

## 3. Entity Relationships

- `users` **1 : 1** `candidate_profiles`
- `users` **1 : 1** `notification_preferences`
- `companies` **1 : N** `job_postings`
- `candidate_profiles` **1 : N** `job_matches`
- `job_postings` **1 : N** `job_matches`
- `candidate_profiles` **1 : N** `applications`
- `job_postings` **1 : N** `applications`
- `job_matches` **1 : 0..1** `applications`
- `users` **1 : N** `notification_logs`

---

## 4. Application State Machine (Planned)

`PENDING_APPROVAL` -> `APPROVED` (explicit user action) -> `SUBMITTED` -> `INTERVIEW` / `OFFER` / `REJECTED`  
Alternative user action: `PENDING_APPROVAL` -> `SKIPPED`
