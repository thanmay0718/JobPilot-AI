# Database Data Dictionary — PlacementPilot AI

This document defines every proposed table and column for **PlacementPilot AI** (**Phase 1, Task 1.3 — Stage A**).

---

## 1. User Management & Authentication

### `users`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique user identifier |
| `email` | `VARCHAR(255)` | NO | UNIQUE (`uq_users_email`) | Normalized lowercase login email |
| `password_hash` | `VARCHAR(255)` | NO | — | BCrypt/Argon2 password hash (never plaintext) |
| `account_status` | `VARCHAR(30)` | NO | `'PENDING_VERIFICATION'` | `ACTIVE`, `INACTIVE`, `SUSPENDED`, `PENDING_VERIFICATION` |
| `email_verified` | `BOOLEAN` | NO | `FALSE` | Whether email ownership is verified |
| `email_verified_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp of email verification |
| `last_login_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp of most recent login |
| `deleted_at` | `TIMESTAMPTZ` | YES | `NULL` | Soft-delete timestamp for account deactivation |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Record creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Record last update timestamp (UTC) |

### `roles`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique role identifier |
| `name` | `VARCHAR(50)` | NO | UNIQUE (`uq_roles_name`) | Role name (`CANDIDATE`, `ADMIN`) |
| `description` | `VARCHAR(255)` | YES | `NULL` | Human-readable role description |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `user_roles`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique mapping identifier |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Assigned user |
| `role_id` | `UUID` | NO | FK -> `roles.id` (RESTRICT) | Assigned role |
| `assigned_at` | `TIMESTAMPTZ` | NO | `NOW()` | Assignment timestamp (UTC) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |

### `refresh_tokens`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique token record identifier |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Token owner |
| `token_hash` | `VARCHAR(255)` | NO | UNIQUE (`uq_refresh_tokens_token_hash`) | SHA-256 hash of refresh token |
| `expires_at` | `TIMESTAMPTZ` | NO | — | Token expiration timestamp (UTC) |
| `revoked_at` | `TIMESTAMPTZ` | YES | `NULL` | Revocation timestamp if logged out/rotated |
| `device_info` | `VARCHAR(255)` | YES | `NULL` | Optional client/user-agent label |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

---

## 2. Candidate Profiles

### `user_profiles`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique profile identifier |
| `user_id` | `UUID` | NO | UNIQUE, FK -> `users.id` (CASCADE) | Owning user (1:1) |
| `full_name` | `VARCHAR(150)` | NO | — | Candidate full name |
| `phone_number` | `VARCHAR(20)` | YES | `NULL` | E.164 or Indian mobile number |
| `college_name` | `VARCHAR(255)` | YES | `NULL` | Primary/current college or university |
| `degree` | `VARCHAR(100)` | YES | `NULL` | Primary degree (e.g., `B.Tech`) |
| `branch` | `VARCHAR(120)` | YES | `NULL` | Specialization (e.g., `Computer Science`) |
| `graduation_year` | `SMALLINT` | YES | CHECK `1990..2050` | Expected or actual graduation year (e.g., `2027`) |
| `academic_score` | `NUMERIC(5, 2)` | YES | CHECK `>= 0` | CGPA or percentage value |
| `academic_score_type` | `VARCHAR(20)` | YES | CHECK `CGPA_10`/`CGPA_4`/`PERCENTAGE` | Scale of `academic_score` |
| `experience_level` | `VARCHAR(30)` | NO | `'FRESHER'` | `INTERN`, `FRESHER`, `JUNIOR`, `MID_LEVEL`, `SENIOR` |
| `total_experience_years` | `NUMERIC(4, 1)` | NO | `0.0`, CHECK `>= 0` | Total professional experience in years |
| `github_url` | `VARCHAR(500)` | YES | `NULL` | GitHub profile URL |
| `linkedin_url` | `VARCHAR(500)` | YES | `NULL` | LinkedIn profile URL |
| `portfolio_url` | `VARCHAR(500)` | YES | `NULL` | Personal portfolio website URL |
| `current_city` | `VARCHAR(100)` | YES | `NULL` | Candidate current city (added in `V14`) |
| `current_state` | `VARCHAR(100)` | YES | `NULL` | Candidate current state/region (added in `V14`) |
| `current_country` | `VARCHAR(100)` | YES | `NULL` | Candidate current country (added in `V14`) |
| `profile_completion_pct` | `SMALLINT` | NO | `0`, CHECK `0..100` | Computed profile completion percentage |
| `is_profile_complete` | `BOOLEAN` | NO | `FALSE` | Whether minimum matching profile fields are complete |
| `onboarding_completed` | `BOOLEAN` | NO | `FALSE` | Whether candidate completed onboarding (added in `V14`) |
| `onboarding_completed_at` | `TIMESTAMPTZ` | YES | `NULL` | Timestamp when onboarding completed (added in `V14`) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `educations`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique education entry ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Candidate user |
| `institution_name` | `VARCHAR(255)` | NO | — | University, college, or school name |
| `degree` | `VARCHAR(100)` | NO | — | Degree or certificate name |
| `field_of_study` | `VARCHAR(120)` | YES | `NULL` | Major/branch/specialization |
| `start_date` | `DATE` | YES | `NULL` | Program start date |
| `end_date` | `DATE` | YES | `NULL` | Program end/expected graduation date |
| `is_current` | `BOOLEAN` | NO | `FALSE` | Whether currently enrolled |
| `grade_value` | `NUMERIC(5, 2)` | YES | CHECK `>= 0` | CGPA or percentage |
| `grade_scale` | `VARCHAR(20)` | YES | CHECK `CGPA_10`/`CGPA_4`/`PERCENTAGE` | Scale of `grade_value` |
| `description` | `TEXT` | YES | `NULL` | Coursework, honors, or academic summary (added in `V14`) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `work_experiences`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique experience entry ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Candidate user |
| `company_name` | `VARCHAR(200)` | NO | — | Employer name |
| `job_title` | `VARCHAR(150)` | NO | — | Role title |
| `employment_type` | `VARCHAR(30)` | NO | — | `FULL_TIME`, `INTERNSHIP`, `PART_TIME`, `CONTRACT`, `FREELANCE` |
| `location` | `VARCHAR(150)` | YES | `NULL` | Work city/country |
| `is_remote` | `BOOLEAN` | NO | `FALSE` | Whether role was remote |
| `start_date` | `DATE` | NO | — | Role start date |
| `end_date` | `DATE` | YES | `NULL` | Role end date (`NULL` if current) |
| `is_current` | `BOOLEAN` | NO | `FALSE` | Whether currently employed here |
| `description` | `TEXT` | YES | `NULL` | Responsibilities and achievements |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `projects`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique project entry ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Candidate user |
| `title` | `VARCHAR(200)` | NO | — | Project title |
| `summary` | `TEXT` | YES | `NULL` | Architecture and impact summary |
| `tech_stack_summary` | `VARCHAR(500)` | YES | `NULL` | Human-readable stack summary |
| `repository_url` | `VARCHAR(500)` | YES | `NULL` | Source code repository URL |
| `live_url` | `VARCHAR(500)` | YES | `NULL` | Deployed demo URL |
| `start_date` | `DATE` | YES | `NULL` | Project start date |
| `end_date` | `DATE` | YES | `NULL` | Project end date |
| `is_current` | `BOOLEAN` | NO | `FALSE` | Whether project is ongoing (added in `V14`) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `resumes`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique resume metadata ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Candidate user |
| `file_name` | `VARCHAR(255)` | NO | — | Original uploaded filename |
| `content_type` | `VARCHAR(100)` | NO | — | MIME type (e.g., `application/pdf`) |
| `file_size_bytes` | `BIGINT` | NO | CHECK `> 0` | File size in bytes |
| `storage_provider` | `VARCHAR(30)` | NO | CHECK `LOCAL`/`S3` | Active storage backend (`LOCAL` in dev, `S3` in prod) |
| `storage_key` | `VARCHAR(500)` | NO | UNIQUE (`uq_resumes_storage_key`) | Object key/path in external storage |
| `checksum_sha256` | `CHAR(64)` | NO | — | SHA-256 digest for integrity verification |
| `uploaded_at` | `TIMESTAMPTZ` | NO | `NOW()` | UTC timestamp when file was uploaded |
| `is_primary` | `BOOLEAN` | NO | `FALSE` | Whether this is the active resume for matching |
| `parse_status` | `VARCHAR(30)` | NO | `'PENDING'` | `PENDING`, `PARSED`, `FAILED` |
| `parsed_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp when AI parsing completed |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

---

## 3. Skills & Preferences

### `skills`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique canonical skill ID |
| `name` | `VARCHAR(100)` | NO | — | Display skill name (e.g., `Java`, `Spring Boot`) |
| `normalized_name` | `VARCHAR(100)` | NO | UNIQUE (`uq_skills_normalized_name`) | Lowercase canonical key (e.g., `java`, `spring_boot`) |
| `category` | `VARCHAR(30)` | NO | — | `TECHNICAL`, `NON_TECHNICAL`, `TOOL`, `DOMAIN` |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `user_skills`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique user-skill mapping ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Candidate user |
| `skill_id` | `UUID` | NO | FK -> `skills.id` (RESTRICT) | Canonical skill |
| `proficiency_level` | `VARCHAR(30)` | NO | — | `BEGINNER`, `INTERMEDIATE`, `ADVANCED`, `EXPERT` |
| `years_of_experience` | `NUMERIC(4, 1)` | YES | CHECK `>= 0` | Years of experience with this skill |
| `is_primary` | `BOOLEAN` | NO | `FALSE` | Highlighted core skill |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `job_preferences`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique preference record ID |
| `user_id` | `UUID` | NO | UNIQUE, FK -> `users.id` (CASCADE) | Candidate user (1:1) |
| `remote_preference` | `VARCHAR(30)` | NO | `'ANY'` | `ONSITE_ONLY`, `HYBRID`, `REMOTE_ONLY`, `ANY` |
| `min_expected_salary` | `NUMERIC(12, 2)` | YES | CHECK `>= 0` | Minimum expected annual compensation |
| `max_expected_salary` | `NUMERIC(12, 2)` | YES | CHECK `>= 0` | Maximum/target annual compensation |
| `salary_currency` | `CHAR(3)` | NO | `'INR'` | ISO-4217 currency code |
| `min_match_score` | `SMALLINT` | NO | `70`, CHECK `0..100` | Minimum match score threshold for feed/alerts |
| `notice_period_days` | `SMALLINT` | YES | CHECK `>= 0` | Notice period in days |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `preferred_locations`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique location preference ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Candidate user |
| `city` | `VARCHAR(100)` | NO | — | Preferred city (e.g., `Bengaluru`, `Remote`) |
| `state` | `VARCHAR(100)` | YES | `NULL` | State/region |
| `country_code` | `CHAR(2)` | NO | `'IN'` | ISO-3166-1 alpha-2 country code |
| `is_remote_region` | `BOOLEAN` | NO | `FALSE` | True if representing remote-India preference |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |

### `preferred_roles`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique role preference ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Candidate user |
| `role_category` | `VARCHAR(60)` | NO | — | Target role enum (`SDE_SOFTWARE_ENGINEER`, `JAVA_BACKEND_DEVELOPER`, `FULL_STACK_DEVELOPER`, `SOFTWARE_ENGINEERING_INTERN`, `GRADUATE_ENGINEER_TRAINEE`) |
| `priority_rank` | `SMALLINT` | NO | `1`, CHECK `>= 1` | Candidate preference ordering |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |

---

## 4. Company Registry

### `companies`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique company identifier |
| `slug` | `VARCHAR(120)` | NO | UNIQUE (`uq_companies_slug`) | Normalized kebab-case identifier (seed `company_id`) |
| `name` | `VARCHAR(200)` | NO | — | Canonical company display name |
| `normalized_name` | `VARCHAR(200)` | YES | INDEX (`idx_companies_normalized_name`) | Lowercase trimmed name for deduplication (added in `V15`) |
| `official_website` | `VARCHAR(500)` | NO | — | Official root website URL |
| `normalized_domain` | `VARCHAR(255)` | NO | UNIQUE (`uq_companies_normalized_domain`) | Normalized root domain for deduplication |
| `careers_url` | `VARCHAR(500)` | YES | `NULL` | Official careers landing page URL |
| `industry` | `VARCHAR(40)` | NO | — | `PRODUCT_TECH`, `IT_SERVICES`, `STARTUP_SCALEUP`, `FINTECH`, `ECOMMERCE_CONSUMER`, `SAAS_ENTERPRISE`, `OTHER_TECH` |
| `description` | `TEXT` | YES | `NULL` | Company overview |
| `country_code` | `CHAR(2)` | NO | `'IN'` | ISO-3166-1 alpha-2 country code |
| `headquarters_location` | `VARCHAR(150)` | NO | — | Primary headquarters or India hub |
| `company_size_category` | `VARCHAR(30)` | NO | — | `STARTUP`, `MID_SIZE`, `LARGE`, `ENTERPRISE` |
| `verification_status` | `VARCHAR(30)` | NO | `'PENDING_VERIFICATION'` | `VERIFIED`, `PENDING_VERIFICATION`, `REJECTED` |
| `last_verified_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp of last verification |
| `is_active` | `BOOLEAN` | NO | `TRUE` | Eligible for discovery when `VERIFIED` and `TRUE` |
| `discovery_priority` | `INTEGER` | NO | `100` | Discovery scheduling priority (added in `V15`) |
| `source_provenance` | `VARCHAR(100)` | YES | `NULL` | Provenance label e.g. `SEED_CSV`, `ADMIN_MANUAL` (added in `V15`) |
| `manual_override` | `BOOLEAN` | NO | `FALSE` | Protects admin-verified data from seed overwrites (added in `V15`) |
| `careers_verification_status` | `VARCHAR(40)` | NO | `'NOT_CHECKED'` | `VERIFIED`, `REDIRECTED`, `UNAVAILABLE`, `BLOCKED`, `REQUIRES_MANUAL_REVIEW`, `NOT_CHECKED` (`V15`) |
| `careers_last_checked_at` | `TIMESTAMPTZ` | YES | `NULL` | Last careers URL probe timestamp (`V15`) |
| `careers_check_notes` | `VARCHAR(500)` | YES | `NULL` | Verification notes or failure reason (`V15`) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `company_sources`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique company hiring source ID |
| `company_id` | `UUID` | NO | FK -> `companies.id` (CASCADE) | Parent company |
| `ats_platform` | `VARCHAR(40)` | NO | `'UNKNOWN'` | `GREENHOUSE`, `LEVER`, `WORKDAY`, `ASHBY`, `SMARTRECRUITERS`, `ICIMS`, `WORKABLE`, `TALEO`, `CUSTOM`, `UNKNOWN` (`V15`) |
| `ats_tenant_identifier` | `VARCHAR(200)` | YES | `NULL` | Verified ATS board/tenant slug |
| `job_source_type` | `VARCHAR(30)` | NO | `'UNKNOWN'` | `ATS_API`, `ATS_BOARD`, `CAREER_PAGE`, `AGGREGATOR`, `UNKNOWN` |
| `source_url` | `VARCHAR(1000)` | NO | — | Verified careers/ATS board URL |
| `is_primary` | `BOOLEAN` | NO | `FALSE` | Primary discovery source for the company |
| `is_active` | `BOOLEAN` | NO | `TRUE` | Whether active for scheduled crawling |
| `last_crawled_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp of last crawl attempt |
| `last_crawl_status` | `VARCHAR(30)` | YES | `NULL` | `SUCCESS`, `FAILED`, `RATE_LIMITED`, `NOT_RUN` |
| `verification_status` | `VARCHAR(40)` | NO | `'NOT_CHECKED'` | URL verification state (`V15`) |
| `health_status` | `VARCHAR(30)` | NO | `'UNKNOWN'` | `HEALTHY`, `DEGRADED`, `FAILING`, `DISABLED`, `UNKNOWN` (`V15`) |
| `ats_confidence` | `VARCHAR(20)` | YES | `NULL` | `HIGH`, `MEDIUM`, `LOW` (`V15`) |
| `ats_confidence_score` | `SMALLINT` | YES | `NULL` | Numeric confidence score `0..100` (`V15`) |
| `ats_evidence` | `TEXT` | YES | `NULL` | Recorded detection signals (`V15`) |
| `last_checked_at` | `TIMESTAMPTZ` | YES | `NULL` | Last check timestamp (`V15`) |
| `last_success_at` | `TIMESTAMPTZ` | YES | `NULL` | Last successful check (`V15`) |
| `last_failure_at` | `TIMESTAMPTZ` | YES | `NULL` | Last failed check (`V15`) |
| `failure_count` | `INTEGER` | NO | `0` | Cumulative failure count (`V15`) |
| `consecutive_failure_count` | `INTEGER` | NO | `0` | Consecutive failures since last success (`V15`) |
| `last_http_status` | `INTEGER` | YES | `NULL` | Last HTTP response code (`V15`) |
| `last_error_category` | `VARCHAR(60)` | YES | `NULL` | Last error classification (`V15`) |
| `last_response_duration_ms` | `BIGINT` | YES | `NULL` | Last probe latency in ms (`V15`) |
| `source_priority` | `INTEGER` | NO | `100` | Source priority (`V15`) |
| `source_provenance` | `VARCHAR(100)` | YES | `NULL` | Provenance label (`V15`) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `company_tags`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique company tag ID |
| `company_id` | `UUID` | NO | FK -> `companies.id` (CASCADE) | Parent company |
| `tag_type` | `VARCHAR(30)` | NO | — | `SUPPORTED_ROLE`, `SECTOR_TAG`, `HIRING_TIER` |
| `tag_value` | `VARCHAR(100)` | NO | — | Tag value (e.g., `JAVA_BACKEND_DEVELOPER`) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |

---

## 5. Job Discovery Infrastructure

### `job_sources`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique job source adapter ID |
| `source_code` | `VARCHAR(60)` | NO | UNIQUE (`uq_job_sources_source_code`) | Adapter identifier (e.g., `GREENHOUSE_API`, `LEVER_API`) |
| `source_name` | `VARCHAR(150)` | NO | — | Human-readable source name |
| `source_category` | `VARCHAR(30)` | NO | — | `ATS_PLATFORM`, `COMPANY_CAREER_PAGE`, `DIRECT_FEED`, `AGGREGATOR` |
| `base_url` | `VARCHAR(500)` | YES | `NULL` | Base API/portal URL |
| `is_active` | `BOOLEAN` | NO | `TRUE` | Whether source adapter is enabled |
| `company_source_id` | `UUID` | YES | FK -> `company_sources.id` (SET NULL) | Associated company source (`V15`) |
| `ats_platform` | `VARCHAR(40)` | NO | `'UNKNOWN'` | ATS provider (`V15`) |
| `source_type` | `VARCHAR(30)` | NO | `'UNKNOWN'` | `ATS_API`, `ATS_BOARD`, `CAREER_PAGE`, `AGGREGATOR`, `UNKNOWN` (`V15`) |
| `discovery_priority` | `INTEGER` | NO | `100` | Scheduling priority (`V15`) |

### `job_collection_runs` (`V16`)
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique collection run ID |
| `job_source_id` | `UUID` | NO | FK -> `job_sources.id` (CASCADE) | Source collected |
| `trigger_type` | `VARCHAR(20)` | NO | `'MANUAL'` | `MANUAL`, `SCHEDULED` |
| `status` | `VARCHAR(20)` | NO | `'RUNNING'` | `RUNNING`, `COMPLETED`, `PARTIAL`, `FAILED` |
| `started_at` | `TIMESTAMPTZ` | NO | — | UTC run start timestamp |
| `finished_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC run completion timestamp |
| `records_collected` | `INTEGER` | NO | `0` | Raw payloads returned by provider |
| `records_created` | `INTEGER` | NO | `0` | New canonical jobs created |
| `records_updated` | `INTEGER` | NO | `0` | Existing jobs refreshed |
| `records_failed` | `INTEGER` | NO | `0` | Payloads that failed normalization/persistence |
| `duplicates_flagged` | `INTEGER` | NO | `0` | Observations flagged `POSSIBLE_DUPLICATE` / `MANUAL_REVIEW_REQUIRED` |
| `new_jobs` | `INTEGER` | NO | `0` | Net new canonical jobs |
| `reposted_jobs` | `INTEGER` | NO | `0` | Previously expired/closed jobs restored to `ACTIVE` |
| `records_marked_inactive` | `INTEGER` | NO | `0` | Source records marked `is_active_at_source = false` |
| `error_category` | `VARCHAR(60)` | YES | `NULL` | Sanitized error category |
| `error_summary` | `VARCHAR(1000)` | YES | `NULL` | Sanitized error summary |
| `rate_limit_per_minute` | `INTEGER` | NO | `30` | Requests per minute limit (`V15`) |
| `concurrency_limit` | `INTEGER` | NO | `1` | Max concurrent fetches (`V15`) |
| `backoff_seconds` | `INTEGER` | NO | `60` | Base retry backoff in seconds (`V15`) |
| `health_status` | `VARCHAR(30)` | NO | `'UNKNOWN'` | `HEALTHY`, `DEGRADED`, `FAILING`, `DISABLED`, `UNKNOWN` (`V15`) |
| `last_attempted_at` | `TIMESTAMPTZ` | YES | `NULL` | Last fetch attempt (`V15`) |
| `last_success_at` | `TIMESTAMPTZ` | YES | `NULL` | Last successful fetch (`V15`) |
| `last_failure_at` | `TIMESTAMPTZ` | YES | `NULL` | Last failed fetch (`V15`) |
| `failure_count` | `INTEGER` | NO | `0` | Total failure count (`V15`) |
| `consecutive_failure_count` | `INTEGER` | NO | `0` | Consecutive failures (`V15`) |
| `last_http_status` | `INTEGER` | YES | `NULL` | Last HTTP status (`V15`) |
| `last_error` | `VARCHAR(500)` | YES | `NULL` | Sanitized error message (`V15`) |
| `last_response_duration_ms` | `BIGINT` | YES | `NULL` | Last fetch latency in ms (`V15`) |
| `source_metadata` | `TEXT` | YES | `NULL` | Non-secret adapter metadata (`V15`) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `jobs`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Canonical job opening ID |
| `company_id` | `UUID` | NO | FK -> `companies.id` (RESTRICT) | Hiring company |
| `canonical_url` | `VARCHAR(1000)` | NO | — | Normalized canonical apply/job URL |
| `canonical_url_hash` | `CHAR(64)` | NO | UNIQUE (`uq_jobs_canonical_url_hash`) | SHA-256 of `canonical_url` for fast unique lookup |
| `dedup_fingerprint` | `CHAR(64)` | NO | — | SHA-256 of normalized `(company_id, normalized_title, role_category)` |
| `title` | `VARCHAR(255)` | NO | — | Job title |
| `normalized_title` | `VARCHAR(255)` | NO | — | Lowercased/cleaned title for deduplication |
| `role_category` | `VARCHAR(60)` | NO | — | Canonical target role category |
| `work_mode` | `VARCHAR(20)` | NO | `'UNSPECIFIED'` | `ONSITE`, `HYBRID`, `REMOTE`, `UNSPECIFIED` |
| `employment_type` | `VARCHAR(30)` | NO | `'FULL_TIME'` | `FULL_TIME`, `INTERNSHIP`, `CONTRACT`, `GET_PROGRAM` |
| `experience_min_years` | `NUMERIC(4, 1)` | YES | CHECK `>= 0` | Minimum required experience (years) |
| `experience_max_years` | `NUMERIC(4, 1)` | YES | CHECK `>= 0` | Maximum experience (years) |
| `graduation_year_min` | `SMALLINT` | YES | CHECK `1990..2050` | Earliest eligible graduation year |
| `graduation_year_max` | `SMALLINT` | YES | CHECK `1990..2050` | Latest eligible graduation year |
| `salary_min` | `NUMERIC(12, 2)` | YES | CHECK `>= 0` | Minimum compensation |
| `salary_max` | `NUMERIC(12, 2)` | YES | CHECK `>= 0` | Maximum compensation |
| `salary_currency` | `CHAR(3)` | YES | `'INR'` | ISO-4217 currency code |
| `description` | `TEXT` | NO | — | Full normalized job description |
| `required_qualifications` | `TEXT` | YES | `NULL` | Extracted/structured qualifications text |
| `status` | `VARCHAR(20)` | NO | `'ACTIVE'`, CHECK `ACTIVE`/`EXPIRED`/`CLOSED` | Job lifecycle status (separated from repost history) |
| `posted_at` | `TIMESTAMPTZ` | YES | `NULL` | Original posting timestamp (UTC) |
| `application_deadline` | `TIMESTAMPTZ` | YES | `NULL` | Application deadline (UTC) |
| `first_seen_at` | `TIMESTAMPTZ` | NO | — | First successful discovery observation (UTC) |
| `last_seen_at` | `TIMESTAMPTZ` | NO | — | Most recent successful observation (UTC; 72h expiration baseline) |
| `expired_at` | `TIMESTAMPTZ` | YES | `NULL` | Timestamp when lifecycle process expired/closed the job |
| `repost_count` | `INTEGER` | NO | `0`, CHECK `>= 0` | Number of times job reopened after expiration/closure |
| `last_reposted_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp of most recent reopening |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `job_locations`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique job-location row ID |
| `job_id` | `UUID` | NO | FK -> `jobs.id` (CASCADE) | Canonical job |
| `city` | `VARCHAR(100)` | YES | `NULL` | Normalized city (e.g., `Bengaluru`) |
| `state` | `VARCHAR(100)` | YES | `NULL` | State/region |
| `country_code` | `CHAR(2)` | NO | `'IN'` | ISO-3166-1 alpha-2 country code |
| `is_remote` | `BOOLEAN` | NO | `FALSE` | Whether location allows remote work |
| `raw_location_text` | `VARCHAR(255)` | NO | — | Original unparsed location string |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |

### `job_skills`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique job-skill mapping ID |
| `job_id` | `UUID` | NO | FK -> `jobs.id` (CASCADE) | Canonical job |
| `skill_id` | `UUID` | NO | FK -> `skills.id` (RESTRICT) | Canonical skill |
| `requirement_type` | `VARCHAR(20)` | NO | `'REQUIRED'` | `REQUIRED` or `PREFERRED` |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |

### `job_source_records`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique source observation ID |
| `job_id` | `UUID` | NO | FK -> `jobs.id` (CASCADE) | Canonical job |
| `job_source_id` | `UUID` | NO | FK -> `job_sources.id` (RESTRICT) | Discovery source adapter |
| `company_source_id` | `UUID` | YES | FK -> `company_sources.id` (SET NULL) | Specific company source if applicable |
| `external_job_id` | `VARCHAR(255)` | NO | — | Source-specific job ID or URL hash |
| `original_url` | `VARCHAR(1000)` | NO | — | Exact URL observed at source |
| `normalized_url` | `VARCHAR(1000)` | NO | — | Canonicalized URL from this source |
| `content_hash` | `CHAR(64)` | NO | — | Hash of source title/description to detect edits |
| `collected_at` | `TIMESTAMPTZ` | NO | — | Latest ingestion run timestamp (UTC) |
| `first_seen_at` | `TIMESTAMPTZ` | NO | — | First observation at this source (UTC) |
| `last_seen_at` | `TIMESTAMPTZ` | NO | — | Latest observation at this source (UTC) |
| `is_active_at_source` | `BOOLEAN` | NO | `TRUE` | Whether still listed at this source |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

---

## 6. Job Matching

### `matching_algorithm_versions`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique algorithm version ID |
| `version_code` | `VARCHAR(50)` | NO | UNIQUE (`uq_matching_algo_version_code`) | Semantic version (e.g., `v1.0.0`) |
| `description` | `TEXT` | NO | — | Scoring weights and methodology summary |
| `is_active` | `BOOLEAN` | NO | `TRUE` | Whether currently active for scoring |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |

### `job_matches`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique match record ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Candidate user |
| `job_id` | `UUID` | NO | FK -> `jobs.id` (CASCADE) | Canonical job |
| `algorithm_version_id` | `UUID` | NO | FK -> `matching_algorithm_versions.id` (RESTRICT) | Algorithm version used |
| `match_score` | `NUMERIC(5, 2)` | NO | CHECK `0..100` | Overall composite match score |
| `skill_match_score` | `NUMERIC(5, 2)` | NO | CHECK `0..100` | Skill overlap score |
| `role_relevance_score` | `NUMERIC(5, 2)` | NO | CHECK `0..100` | Role category/title alignment score |
| `location_compatible` | `BOOLEAN` | NO | — | Whether job matches user location/remote prefs |
| `graduation_eligible` | `BOOLEAN` | NO | — | Whether user meets graduation year criteria |
| `experience_compatible` | `BOOLEAN` | NO | — | Whether user meets experience range |
| `is_latest` | `BOOLEAN` | NO | `TRUE` | True for the active/current match; historical runs retain `FALSE` |
| `is_stale` | `BOOLEAN` | NO | `FALSE` | True when profile or job changed since scoring |
| `generated_at` | `TIMESTAMPTZ` | NO | — | UTC timestamp when match was computed |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `match_explanations`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique explanation ID |
| `job_match_id` | `UUID` | NO | UNIQUE, FK -> `job_matches.id` (CASCADE) | Parent match (1:1) |
| `summary` | `TEXT` | NO | — | Human-readable AI match rationale |
| `matched_skills_summary` | `TEXT` | YES | `NULL` | Summary of matched skills |
| `missing_skills_summary` | `TEXT` | YES | `NULL` | Summary of skill gaps |
| `eligibility_notes` | `TEXT` | YES | `NULL` | Graduation/location/experience fit notes |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

---

## 7. Application Tracking

### `applications`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique application ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Candidate user |
| `job_id` | `UUID` | NO | FK -> `jobs.id` (RESTRICT) | Target canonical job |
| `job_match_id` | `UUID` | YES | FK -> `job_matches.id` (SET NULL) | Originating match if any |
| `application_url` | `VARCHAR(1000)` | NO | — | Apply URL snapshot at approval/submission |
| `status` | `VARCHAR(30)` | NO | `'PENDING_APPROVAL'` | `PENDING_APPROVAL`, `APPROVED`, `SKIPPED`, `SUBMITTED`, `INTERVIEW`, `OFFER`, `REJECTED`, `WITHDRAWN` |
| `user_approved_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp of explicit user approval |
| `applied_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp of submission |
| `notes` | `TEXT` | YES | `NULL` | Candidate notes |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `application_events`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique immutable event ID |
| `application_id` | `UUID` | NO | FK -> `applications.id` (CASCADE) | Parent application |
| `from_status` | `VARCHAR(30)` | YES | `NULL` | Previous status (`NULL` on initial creation) |
| `to_status` | `VARCHAR(30)` | NO | — | New status |
| `actor_type` | `VARCHAR(20)` | NO | — | `USER` or `SYSTEM` |
| `actor_user_id` | `UUID` | YES | FK -> `users.id` (SET NULL) | User who triggered the transition |
| `comment` | `TEXT` | YES | `NULL` | Optional transition reason/note |
| `occurred_at` | `TIMESTAMPTZ` | NO | `NOW()` | Event timestamp (UTC) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Record insertion timestamp (UTC) |

---

## 8. Notifications

### `notification_preferences`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique preference ID |
| `user_id` | `UUID` | NO | UNIQUE, FK -> `users.id` (CASCADE) | Candidate user (1:1) |
| `timezone` | `VARCHAR(64)` | NO | `'Asia/Kolkata'` | IANA timezone identifier for quiet hours and schedules |
| `email_enabled` | `BOOLEAN` | NO | `TRUE` | Enable Gmail/email alerts |
| `whatsapp_enabled` | `BOOLEAN` | NO | `FALSE` | Enable WhatsApp alerts |
| `in_app_enabled` | `BOOLEAN` | NO | `TRUE` | Enable in-app notifications |
| `immediate_enabled` | `BOOLEAN` | NO | `TRUE` | Dispatch alerts immediately on match |
| `min_match_score` | `SMALLINT` | NO | `75`, CHECK `0..100` | Minimum match score for outbound alerts |
| `quiet_hours_start` | `TIME` | YES | `NULL` | Optional quiet hours start (evaluated in `timezone`) |
| `quiet_hours_end` | `TIME` | YES | `NULL` | Optional quiet hours end (evaluated in `timezone`) |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `notifications`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique notification ID |
| `user_id` | `UUID` | NO | FK -> `users.id` (CASCADE) | Recipient user |
| `job_match_id` | `UUID` | YES | FK -> `job_matches.id` (SET NULL) | Related match if applicable |
| `notification_type` | `VARCHAR(40)` | NO | — | `JOB_MATCH_ALERT`, `APPLICATION_UPDATE`, `SYSTEM_ALERT` |
| `title` | `VARCHAR(200)` | NO | — | Short notification heading |
| `body` | `TEXT` | NO | — | Notification message body |
| `is_read` | `BOOLEAN` | NO | `FALSE` | In-app read state |
| `read_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp when marked read |
| `idempotency_key` | `VARCHAR(120)` | NO | UNIQUE (`uq_notifications_idempotency_key`) | Prevents duplicate logical notifications |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |

### `notification_delivery_logs`
| Column | Data Type | Nullable | Default / Constraints | Description |
| --- | --- | --- | --- | --- |
| `id` | `UUID` | NO | PK | Unique delivery log ID |
| `notification_id` | `UUID` | NO | FK -> `notifications.id` (CASCADE) | Parent notification |
| `channel` | `VARCHAR(20)` | NO | — | `EMAIL`, `WHATSAPP`, `IN_APP` |
| `delivery_status` | `VARCHAR(20)` | NO | `'PENDING'` | `PENDING`, `SENT`, `FAILED`, `RETRY_SCHEDULED`, `DEAD_LETTER` |
| `attempt_count` | `SMALLINT` | NO | `0`, CHECK `>= 0` | Number of delivery attempts made |
| `max_attempts` | `SMALLINT` | NO | `3`, CHECK `>= 1` | Maximum retry attempts allowed |
| `next_retry_at` | `TIMESTAMPTZ` | YES | `NULL` | Scheduled next retry timestamp (UTC) |
| `provider_message_id` | `VARCHAR(255)` | YES | `NULL` | External provider message/receipt ID |
| `error_code` | `VARCHAR(60)` | YES | `NULL` | Provider or transport error code |
| `error_message` | `TEXT` | YES | `NULL` | Failure diagnostic message |
| `idempotency_key` | `VARCHAR(150)` | NO | UNIQUE (`uq_notification_delivery_idempotency_key`) | Prevents duplicate channel dispatches |
| `sent_at` | `TIMESTAMPTZ` | YES | `NULL` | UTC timestamp of successful delivery |
| `created_at` | `TIMESTAMPTZ` | NO | `NOW()` | Creation timestamp (UTC) |
| `updated_at` | `TIMESTAMPTZ` | NO | `NOW()` | Last update timestamp (UTC) |
