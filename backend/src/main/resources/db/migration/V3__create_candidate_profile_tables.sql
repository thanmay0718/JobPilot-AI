-- ==============================================================================
-- V3: Candidate Profiles
-- Tables: user_profiles, educations, work_experiences, projects, resumes
-- ==============================================================================

CREATE TABLE user_profiles (
    id                     UUID          NOT NULL,
    user_id                UUID          NOT NULL,
    full_name              VARCHAR(150)  NOT NULL,
    phone_number           VARCHAR(20)   NULL,
    college_name           VARCHAR(255)  NULL,
    degree                 VARCHAR(100)  NULL,
    branch                 VARCHAR(120)  NULL,
    graduation_year        SMALLINT      NULL,
    academic_score         NUMERIC(5, 2) NULL,
    academic_score_type    VARCHAR(20)   NULL,
    experience_level       VARCHAR(30)   NOT NULL DEFAULT 'FRESHER',
    total_experience_years NUMERIC(4, 1) NOT NULL DEFAULT 0.0,
    github_url             VARCHAR(500)  NULL,
    linkedin_url           VARCHAR(500)  NULL,
    portfolio_url          VARCHAR(500)  NULL,
    profile_completion_pct SMALLINT      NOT NULL DEFAULT 0,
    is_profile_complete    BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at             TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_user_profiles PRIMARY KEY (id),
    CONSTRAINT uq_user_profiles_user_id UNIQUE (user_id),
    CONSTRAINT fk_user_profiles_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_user_profiles_grad_year CHECK (graduation_year IS NULL OR graduation_year BETWEEN 1990 AND 2050),
    CONSTRAINT chk_user_profiles_academic_score CHECK (academic_score IS NULL OR academic_score >= 0),
    CONSTRAINT chk_user_profiles_academic_score_type CHECK (
        academic_score_type IS NULL OR academic_score_type IN ('CGPA_10', 'CGPA_4', 'PERCENTAGE')
    ),
    CONSTRAINT chk_user_profiles_experience_level CHECK (
        experience_level IN ('INTERN', 'FRESHER', 'JUNIOR', 'MID_LEVEL', 'SENIOR')
    ),
    CONSTRAINT chk_user_profiles_total_exp CHECK (total_experience_years >= 0),
    CONSTRAINT chk_user_profiles_completion_pct CHECK (profile_completion_pct BETWEEN 0 AND 100)
);

CREATE INDEX idx_user_profiles_grad_exp ON user_profiles (graduation_year, experience_level);

CREATE TABLE educations (
    id               UUID          NOT NULL,
    user_id          UUID          NOT NULL,
    institution_name VARCHAR(255)  NOT NULL,
    degree           VARCHAR(100)  NOT NULL,
    field_of_study   VARCHAR(120)  NULL,
    start_date       DATE          NULL,
    end_date         DATE          NULL,
    is_current       BOOLEAN       NOT NULL DEFAULT FALSE,
    grade_value      NUMERIC(5, 2) NULL,
    grade_scale      VARCHAR(20)   NULL,
    created_at       TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_educations PRIMARY KEY (id),
    CONSTRAINT fk_educations_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_educations_grade_value CHECK (grade_value IS NULL OR grade_value >= 0),
    CONSTRAINT chk_educations_grade_scale CHECK (
        grade_scale IS NULL OR grade_scale IN ('CGPA_10', 'CGPA_4', 'PERCENTAGE')
    )
);

CREATE INDEX idx_educations_user_id ON educations (user_id);

CREATE TABLE work_experiences (
    id              UUID         NOT NULL,
    user_id         UUID         NOT NULL,
    company_name    VARCHAR(200) NOT NULL,
    job_title       VARCHAR(150) NOT NULL,
    employment_type VARCHAR(30)  NOT NULL,
    location        VARCHAR(150) NULL,
    is_remote       BOOLEAN      NOT NULL DEFAULT FALSE,
    start_date      DATE         NOT NULL,
    end_date        DATE         NULL,
    is_current      BOOLEAN      NOT NULL DEFAULT FALSE,
    description     TEXT         NULL,
    created_at      TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_work_experiences PRIMARY KEY (id),
    CONSTRAINT fk_work_experiences_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_work_experiences_type CHECK (
        employment_type IN ('FULL_TIME', 'INTERNSHIP', 'PART_TIME', 'CONTRACT', 'FREELANCE')
    )
);

CREATE INDEX idx_work_experiences_user_id ON work_experiences (user_id);

CREATE TABLE projects (
    id                 UUID         NOT NULL,
    user_id            UUID         NOT NULL,
    title              VARCHAR(200) NOT NULL,
    summary            TEXT         NULL,
    tech_stack_summary VARCHAR(500) NULL,
    repository_url     VARCHAR(500) NULL,
    live_url           VARCHAR(500) NULL,
    start_date         DATE         NULL,
    end_date           DATE         NULL,
    created_at         TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_projects PRIMARY KEY (id),
    CONSTRAINT fk_projects_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
);

CREATE INDEX idx_projects_user_id ON projects (user_id);

CREATE TABLE resumes (
    id               UUID         NOT NULL,
    user_id          UUID         NOT NULL,
    file_name        VARCHAR(255) NOT NULL,
    content_type     VARCHAR(100) NOT NULL,
    file_size_bytes  BIGINT       NOT NULL,
    storage_provider VARCHAR(30)  NOT NULL,
    storage_key      VARCHAR(500) NOT NULL,
    checksum_sha256  CHAR(64)     NOT NULL,
    uploaded_at      TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    is_primary       BOOLEAN      NOT NULL DEFAULT FALSE,
    parse_status     VARCHAR(30)  NOT NULL DEFAULT 'PENDING',
    parsed_at        TIMESTAMP WITH TIME ZONE  NULL,
    created_at       TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_resumes PRIMARY KEY (id),
    CONSTRAINT uq_resumes_storage_key UNIQUE (storage_key),
    CONSTRAINT fk_resumes_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_resumes_file_size CHECK (file_size_bytes > 0),
    CONSTRAINT chk_resumes_storage_provider CHECK (storage_provider IN ('LOCAL', 'S3')),
    CONSTRAINT chk_resumes_parse_status CHECK (parse_status IN ('PENDING', 'PARSED', 'FAILED'))
);

CREATE INDEX idx_resumes_user_id ON resumes (user_id);
