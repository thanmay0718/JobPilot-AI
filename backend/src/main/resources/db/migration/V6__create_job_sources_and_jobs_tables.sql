-- ==============================================================================
-- V6: Job Sources and Canonical Jobs
-- Tables: job_sources, jobs
-- ==============================================================================

CREATE TABLE job_sources (
    id              UUID         NOT NULL,
    source_code     VARCHAR(60)  NOT NULL,
    source_name     VARCHAR(150) NOT NULL,
    source_category VARCHAR(30)  NOT NULL,
    base_url        VARCHAR(500) NULL,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_job_sources PRIMARY KEY (id),
    CONSTRAINT uq_job_sources_source_code UNIQUE (source_code),
    CONSTRAINT chk_job_sources_category CHECK (
        source_category IN ('ATS_PLATFORM', 'COMPANY_CAREER_PAGE', 'DIRECT_FEED', 'AGGREGATOR')
    )
);

CREATE TABLE jobs (
    id                      UUID           NOT NULL,
    company_id              UUID           NOT NULL,
    canonical_url           VARCHAR(1000)  NOT NULL,
    canonical_url_hash      CHAR(64)       NOT NULL,
    dedup_fingerprint       CHAR(64)       NOT NULL,
    title                   VARCHAR(255)   NOT NULL,
    normalized_title        VARCHAR(255)   NOT NULL,
    role_category           VARCHAR(60)    NOT NULL,
    work_mode               VARCHAR(20)    NOT NULL DEFAULT 'UNSPECIFIED',
    employment_type         VARCHAR(30)    NOT NULL DEFAULT 'FULL_TIME',
    experience_min_years    NUMERIC(4, 1)  NULL,
    experience_max_years    NUMERIC(4, 1)  NULL,
    graduation_year_min     SMALLINT       NULL,
    graduation_year_max     SMALLINT       NULL,
    salary_min              NUMERIC(12, 2) NULL,
    salary_max              NUMERIC(12, 2) NULL,
    salary_currency         CHAR(3)        NULL DEFAULT 'INR',
    description             TEXT           NOT NULL,
    required_qualifications TEXT           NULL,
    status                  VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',
    posted_at               TIMESTAMP WITH TIME ZONE    NULL,
    application_deadline    TIMESTAMP WITH TIME ZONE    NULL,
    first_seen_at           TIMESTAMP WITH TIME ZONE    NOT NULL,
    last_seen_at            TIMESTAMP WITH TIME ZONE    NOT NULL,
    expired_at              TIMESTAMP WITH TIME ZONE    NULL,
    repost_count            INTEGER        NOT NULL DEFAULT 0,
    last_reposted_at        TIMESTAMP WITH TIME ZONE    NULL,
    created_at              TIMESTAMP WITH TIME ZONE    NOT NULL DEFAULT NOW(),
    updated_at              TIMESTAMP WITH TIME ZONE    NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_jobs PRIMARY KEY (id),
    CONSTRAINT uq_jobs_canonical_url_hash UNIQUE (canonical_url_hash),
    CONSTRAINT fk_jobs_company FOREIGN KEY (company_id) REFERENCES companies (id) ON DELETE RESTRICT,
    CONSTRAINT chk_jobs_role_category CHECK (
        role_category IN (
            'SDE_SOFTWARE_ENGINEER',
            'JAVA_BACKEND_DEVELOPER',
            'FULL_STACK_DEVELOPER',
            'SOFTWARE_ENGINEERING_INTERN',
            'GRADUATE_ENGINEER_TRAINEE'
        )
    ),
    CONSTRAINT chk_jobs_work_mode CHECK (work_mode IN ('ONSITE', 'HYBRID', 'REMOTE', 'UNSPECIFIED')),
    CONSTRAINT chk_jobs_employment_type CHECK (
        employment_type IN ('FULL_TIME', 'INTERNSHIP', 'CONTRACT', 'GET_PROGRAM')
    ),
    CONSTRAINT chk_jobs_exp_min CHECK (experience_min_years IS NULL OR experience_min_years >= 0),
    CONSTRAINT chk_jobs_exp_max CHECK (experience_max_years IS NULL OR experience_max_years >= 0),
    CONSTRAINT chk_jobs_grad_min CHECK (graduation_year_min IS NULL OR graduation_year_min BETWEEN 1990 AND 2050),
    CONSTRAINT chk_jobs_grad_max CHECK (graduation_year_max IS NULL OR graduation_year_max BETWEEN 1990 AND 2050),
    CONSTRAINT chk_jobs_salary_min CHECK (salary_min IS NULL OR salary_min >= 0),
    CONSTRAINT chk_jobs_salary_max CHECK (salary_max IS NULL OR salary_max >= 0),
    CONSTRAINT chk_jobs_status CHECK (status IN ('ACTIVE', 'EXPIRED', 'CLOSED')),
    CONSTRAINT chk_jobs_repost_count CHECK (repost_count >= 0)
);

CREATE INDEX idx_jobs_status_posted_at ON jobs (status, posted_at DESC);
CREATE INDEX idx_jobs_status_last_seen ON jobs (status, last_seen_at);
CREATE INDEX idx_jobs_company_dedup ON jobs (company_id, dedup_fingerprint);
CREATE INDEX idx_jobs_role_status ON jobs (role_category, status);
