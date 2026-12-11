# Database ER Diagram — PlacementPilot AI

This document visualizes the complete PostgreSQL entity-relationship model for **PlacementPilot AI** (**Phase 1, Task 1.3 — Stage A**).

> [!NOTE]
> All primary keys (`id`) are `UUID`. All timestamps use `TIMESTAMPTZ` (UTC).

---

## 1. User Management, Profiles, Skills & Preferences

```mermaid
erDiagram
    users ||--o{ user_roles : "assigned"
    roles ||--o{ user_roles : "granted_to"
    users ||--o{ refresh_tokens : "holds"
    users ||--|| user_profiles : "has"
    users ||--o{ educations : "has"
    users ||--o{ work_experiences : "has"
    users ||--o{ projects : "has"
    users ||--o{ resumes : "uploads"
    users ||--o{ user_skills : "possesses"
    skills ||--o{ user_skills : "referenced_in"
    users ||--|| job_preferences : "configures"
    users ||--o{ preferred_locations : "targets"
    users ||--o{ preferred_roles : "targets"

    users {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar account_status
        boolean email_verified
        timestamptz last_login_at
        timestamptz deleted_at
    }
    roles {
        uuid id PK
        varchar name UK
    }
    user_roles {
        uuid id PK
        uuid user_id FK
        uuid role_id FK
    }
    refresh_tokens {
        uuid id PK
        uuid user_id FK
        varchar token_hash UK
        timestamptz expires_at
        timestamptz revoked_at
    }
    user_profiles {
        uuid id PK
        uuid user_id UK,FK
        varchar full_name
        smallint graduation_year
        varchar experience_level
        boolean is_profile_complete
    }
    educations {
        uuid id PK
        uuid user_id FK
        varchar institution_name
        varchar degree
    }
    work_experiences {
        uuid id PK
        uuid user_id FK
        varchar company_name
        varchar job_title
    }
    projects {
        uuid id PK
        uuid user_id FK
        varchar title
    }
    resumes {
        uuid id PK
        uuid user_id FK
        varchar storage_provider
        varchar storage_key UK
        timestamptz uploaded_at
        boolean is_primary
        varchar parse_status
    }
    skills {
        uuid id PK
        varchar normalized_name UK
        varchar category
    }
    user_skills {
        uuid id PK
        uuid user_id FK
        uuid skill_id FK
        varchar proficiency_level
    }
    job_preferences {
        uuid id PK
        uuid user_id UK,FK
        varchar remote_preference
        numeric min_expected_salary
        numeric max_expected_salary
    }
    preferred_locations {
        uuid id PK
        uuid user_id FK
        varchar city
        char country_code
    }
    preferred_roles {
        uuid id PK
        uuid user_id FK
        varchar role_category
    }
```

---

## 2. Companies, Job Discovery, Matching, Applications & Notifications

```mermaid
erDiagram
    companies ||--o{ company_sources : "hires_via"
    companies ||--o{ company_tags : "tagged_with"
    companies ||--o{ jobs : "offers"
    jobs ||--o{ job_locations : "located_at"
    jobs ||--o{ job_skills : "requires"
    skills ||--o{ job_skills : "required_by"
    jobs ||--o{ job_source_records : "observed_in"
    job_sources ||--o{ job_source_records : "collects"
    company_sources ||--o{ job_source_records : "feeds"

    users ||--o{ job_matches : "matched_to"
    jobs ||--o{ job_matches : "matched_for"
    matching_algorithm_versions ||--o{ job_matches : "computed_by"
    job_matches ||--|| match_explanations : "explained_by"

    users ||--o{ applications : "submits"
    jobs ||--o{ applications : "receives"
    job_matches ||--o{ applications : "originates_from"
    applications ||--o{ application_events : "tracks"

    users ||--|| notification_preferences : "configures"
    users ||--o{ notifications : "receives"
    job_matches ||--o{ notifications : "triggers"
    notifications ||--o{ notification_delivery_logs : "delivered_via"

    companies {
        uuid id PK
        varchar slug UK
        varchar normalized_domain UK
        varchar verification_status
        boolean is_active
    }
    company_sources {
        uuid id PK
        uuid company_id FK
        varchar ats_platform
        varchar job_source_type
        varchar source_url
    }
    company_tags {
        uuid id PK
        uuid company_id FK
        varchar tag_type
        varchar tag_value
    }
    job_sources {
        uuid id PK
        varchar source_code UK
        varchar source_category
    }
    jobs {
        uuid id PK
        uuid company_id FK
        char canonical_url_hash UK
        char dedup_fingerprint
        varchar role_category
        varchar status
        timestamptz last_seen_at
        integer repost_count
        timestamptz last_reposted_at
    }
    job_locations {
        uuid id PK
        uuid job_id FK
        varchar city
        boolean is_remote
    }
    job_skills {
        uuid id PK
        uuid job_id FK
        uuid skill_id FK
        varchar requirement_type
    }
    job_source_records {
        uuid id PK
        uuid job_id FK
        uuid job_source_id FK
        uuid collection_run_id FK
        varchar processing_status
        varchar dedup_decision
    }
    job_collection_runs {
        uuid id PK
        uuid job_source_id FK
        varchar trigger_type
        varchar status
        timestamptz started_at
        timestamptz finished_at
    }
        uuid company_source_id FK
        varchar external_job_id
    }
    matching_algorithm_versions {
        uuid id PK
        varchar version_code UK
        boolean is_active
    }
    job_matches {
        uuid id PK
        uuid user_id FK
        uuid job_id FK
        uuid algorithm_version_id FK
        numeric match_score
        boolean is_latest
        boolean is_stale
    }
    match_explanations {
        uuid id PK
        uuid job_match_id UK,FK
        text summary
    }
    applications {
        uuid id PK
        uuid user_id FK
        uuid job_id FK
        uuid job_match_id FK
        varchar status
    }
    application_events {
        uuid id PK
        uuid application_id FK
        varchar from_status
        varchar to_status
        uuid actor_user_id FK
    }
    notification_preferences {
        uuid id PK
        uuid user_id UK,FK
        varchar timezone
        boolean email_enabled
        boolean whatsapp_enabled
        boolean immediate_enabled
    }
    notifications {
        uuid id PK
        uuid user_id FK
        uuid job_match_id FK
        varchar idempotency_key UK
        boolean is_read
    }
    notification_delivery_logs {
        uuid id PK
        uuid notification_id FK
        varchar channel
        varchar delivery_status
        varchar idempotency_key UK
    }
```
