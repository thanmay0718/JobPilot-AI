-- ==============================================================================
-- V7: Job Relationships and Source Observations
-- Tables: job_locations, job_skills, job_source_records
-- ==============================================================================

CREATE TABLE job_locations (
    id                UUID         NOT NULL,
    job_id            UUID         NOT NULL,
    city              VARCHAR(100) NULL,
    state             VARCHAR(100) NULL,
    country_code      CHAR(2)      NOT NULL DEFAULT 'IN',
    is_remote         BOOLEAN      NOT NULL DEFAULT FALSE,
    raw_location_text VARCHAR(255) NOT NULL,
    created_at        TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_job_locations PRIMARY KEY (id),
    CONSTRAINT uq_job_locations_job_city_country_remote UNIQUE NULLS NOT DISTINCT (job_id, city, country_code, is_remote),
    CONSTRAINT fk_job_locations_job FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE CASCADE
);

CREATE INDEX idx_job_locations_city_remote ON job_locations (city, is_remote);

CREATE TABLE job_skills (
    id               UUID        NOT NULL,
    job_id           UUID        NOT NULL,
    skill_id         UUID        NOT NULL,
    requirement_type VARCHAR(20) NOT NULL DEFAULT 'REQUIRED',
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_job_skills PRIMARY KEY (id),
    CONSTRAINT uq_job_skills_job_skill UNIQUE (job_id, skill_id),
    CONSTRAINT fk_job_skills_job FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE CASCADE,
    CONSTRAINT fk_job_skills_skill FOREIGN KEY (skill_id) REFERENCES skills (id) ON DELETE RESTRICT,
    CONSTRAINT chk_job_skills_requirement_type CHECK (requirement_type IN ('REQUIRED', 'PREFERRED'))
);

CREATE INDEX idx_job_skills_skill_id ON job_skills (skill_id);

CREATE TABLE job_source_records (
    id                   UUID          NOT NULL,
    job_id               UUID          NOT NULL,
    job_source_id        UUID          NOT NULL,
    company_source_id    UUID          NULL,
    external_job_id      VARCHAR(255)  NOT NULL,
    original_url         VARCHAR(1000) NOT NULL,
    normalized_url       VARCHAR(1000) NOT NULL,
    content_hash         CHAR(64)      NOT NULL,
    collected_at         TIMESTAMP WITH TIME ZONE   NOT NULL,
    first_seen_at        TIMESTAMP WITH TIME ZONE   NOT NULL,
    last_seen_at         TIMESTAMP WITH TIME ZONE   NOT NULL,
    is_active_at_source  BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at           TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_job_source_records PRIMARY KEY (id),
    CONSTRAINT uq_job_source_records_source_external_id UNIQUE (job_source_id, external_job_id),
    CONSTRAINT fk_job_source_records_job FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE CASCADE,
    CONSTRAINT fk_job_source_records_job_source FOREIGN KEY (job_source_id) REFERENCES job_sources (id) ON DELETE RESTRICT,
    CONSTRAINT fk_job_source_records_company_source FOREIGN KEY (company_source_id) REFERENCES company_sources (id) ON DELETE SET NULL
);

CREATE INDEX idx_job_source_records_job_id ON job_source_records (job_id);
