-- ==============================================================================
-- V4: Skills and Preferences
-- Tables: skills, user_skills, job_preferences, preferred_locations, preferred_roles
-- ==============================================================================

CREATE TABLE skills (
    id              UUID         NOT NULL,
    name            VARCHAR(100) NOT NULL,
    normalized_name VARCHAR(100) NOT NULL,
    category        VARCHAR(30)  NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_skills PRIMARY KEY (id),
    CONSTRAINT uq_skills_normalized_name UNIQUE (normalized_name),
    CONSTRAINT chk_skills_category CHECK (
        category IN ('TECHNICAL', 'NON_TECHNICAL', 'TOOL', 'DOMAIN')
    )
);

CREATE TABLE user_skills (
    id                  UUID          NOT NULL,
    user_id             UUID          NOT NULL,
    skill_id            UUID          NOT NULL,
    proficiency_level   VARCHAR(30)   NOT NULL,
    years_of_experience NUMERIC(4, 1) NULL,
    is_primary          BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_user_skills PRIMARY KEY (id),
    CONSTRAINT uq_user_skills_user_skill UNIQUE (user_id, skill_id),
    CONSTRAINT fk_user_skills_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_skills_skill FOREIGN KEY (skill_id) REFERENCES skills (id) ON DELETE RESTRICT,
    CONSTRAINT chk_user_skills_proficiency CHECK (
        proficiency_level IN ('BEGINNER', 'INTERMEDIATE', 'ADVANCED', 'EXPERT')
    ),
    CONSTRAINT chk_user_skills_years CHECK (years_of_experience IS NULL OR years_of_experience >= 0)
);

CREATE INDEX idx_user_skills_skill_id ON user_skills (skill_id);

CREATE TABLE job_preferences (
    id                  UUID           NOT NULL,
    user_id             UUID           NOT NULL,
    remote_preference   VARCHAR(30)    NOT NULL DEFAULT 'ANY',
    min_expected_salary NUMERIC(12, 2) NULL,
    max_expected_salary NUMERIC(12, 2) NULL,
    salary_currency     CHAR(3)        NOT NULL DEFAULT 'INR',
    min_match_score     SMALLINT       NOT NULL DEFAULT 70,
    notice_period_days  SMALLINT       NULL,
    created_at          TIMESTAMP WITH TIME ZONE    NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP WITH TIME ZONE    NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_job_preferences PRIMARY KEY (id),
    CONSTRAINT uq_job_preferences_user_id UNIQUE (user_id),
    CONSTRAINT fk_job_preferences_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_job_preferences_remote CHECK (
        remote_preference IN ('ONSITE_ONLY', 'HYBRID', 'REMOTE_ONLY', 'ANY')
    ),
    CONSTRAINT chk_job_preferences_min_salary CHECK (min_expected_salary IS NULL OR min_expected_salary >= 0),
    CONSTRAINT chk_job_preferences_max_salary CHECK (max_expected_salary IS NULL OR max_expected_salary >= 0),
    CONSTRAINT chk_job_preferences_min_score CHECK (min_match_score BETWEEN 0 AND 100),
    CONSTRAINT chk_job_preferences_notice CHECK (notice_period_days IS NULL OR notice_period_days >= 0)
);

CREATE TABLE preferred_locations (
    id               UUID         NOT NULL,
    user_id          UUID         NOT NULL,
    city             VARCHAR(100) NOT NULL,
    state            VARCHAR(100) NULL,
    country_code     CHAR(2)      NOT NULL DEFAULT 'IN',
    is_remote_region BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_preferred_locations PRIMARY KEY (id),
    CONSTRAINT uq_preferred_locations_user_city_country UNIQUE (user_id, city, country_code),
    CONSTRAINT fk_preferred_locations_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE TABLE preferred_roles (
    id            UUID        NOT NULL,
    user_id       UUID        NOT NULL,
    role_category VARCHAR(60) NOT NULL,
    priority_rank SMALLINT    NOT NULL DEFAULT 1,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_preferred_roles PRIMARY KEY (id),
    CONSTRAINT uq_preferred_roles_user_role UNIQUE (user_id, role_category),
    CONSTRAINT fk_preferred_roles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_preferred_roles_category CHECK (
        role_category IN (
            'SDE_SOFTWARE_ENGINEER',
            'JAVA_BACKEND_DEVELOPER',
            'FULL_STACK_DEVELOPER',
            'SOFTWARE_ENGINEERING_INTERN',
            'GRADUATE_ENGINEER_TRAINEE'
        )
    ),
    CONSTRAINT chk_preferred_roles_priority CHECK (priority_rank >= 1)
);
