-- ==============================================================================
-- V8: Matching Foundation
-- Tables: matching_algorithm_versions, job_matches
-- ==============================================================================

CREATE TABLE matching_algorithm_versions (
    id           UUID        NOT NULL,
    version_code VARCHAR(50) NOT NULL,
    description  TEXT        NOT NULL,
    is_active    BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_matching_algorithm_versions PRIMARY KEY (id),
    CONSTRAINT uq_matching_algo_version_code UNIQUE (version_code)
);

CREATE TABLE job_matches (
    id                    UUID          NOT NULL,
    user_id               UUID          NOT NULL,
    job_id                UUID          NOT NULL,
    algorithm_version_id  UUID          NOT NULL,
    match_score           NUMERIC(5, 2) NOT NULL,
    skill_match_score     NUMERIC(5, 2) NOT NULL,
    role_relevance_score  NUMERIC(5, 2) NOT NULL,
    location_compatible   BOOLEAN       NOT NULL,
    graduation_eligible   BOOLEAN       NOT NULL,
    experience_compatible BOOLEAN       NOT NULL,
    is_latest             BOOLEAN       NOT NULL DEFAULT TRUE,
    is_stale              BOOLEAN       NOT NULL DEFAULT FALSE,
    generated_at          TIMESTAMP WITH TIME ZONE   NOT NULL,
    created_at            TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_job_matches PRIMARY KEY (id),
    CONSTRAINT fk_job_matches_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_job_matches_job FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE CASCADE,
    CONSTRAINT fk_job_matches_algo_version FOREIGN KEY (algorithm_version_id) REFERENCES matching_algorithm_versions (id) ON DELETE RESTRICT,
    CONSTRAINT chk_job_matches_score CHECK (match_score BETWEEN 0 AND 100),
    CONSTRAINT chk_job_matches_skill_score CHECK (skill_match_score BETWEEN 0 AND 100),
    CONSTRAINT chk_job_matches_role_score CHECK (role_relevance_score BETWEEN 0 AND 100)
);

CREATE INDEX idx_job_matches_job_id ON job_matches (job_id);
CREATE INDEX idx_job_matches_user_generated ON job_matches (user_id, generated_at DESC);
