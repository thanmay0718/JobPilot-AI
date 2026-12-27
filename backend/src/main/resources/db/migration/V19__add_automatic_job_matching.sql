-- ==============================================================================
-- V19: Automatic Job Matching Engine (Task 1.11)
-- Adds deterministic input fingerprinting and match qualification columns to
-- job_matches, and introduces auto_match_evaluations for bounded retry,
-- idempotency, and restart recovery.
-- Preserves V1-V18 immutability.
-- ==============================================================================

ALTER TABLE job_matches
    ADD COLUMN input_fingerprint VARCHAR(64) NULL;

ALTER TABLE job_matches
    ADD COLUMN qualification_status VARCHAR(30) NULL;

ALTER TABLE job_matches
    ADD COLUMN qualification_reason VARCHAR(500) NULL;

ALTER TABLE job_matches
    ADD CONSTRAINT chk_job_matches_qualification_status
        CHECK (
            qualification_status IS NULL OR qualification_status IN (
                'QUALIFIED',
                'BELOW_THRESHOLD',
                'LOW_CONFIDENCE',
                'INSUFFICIENT_DATA',
                'LOCATION_MISMATCH',
                'WORK_MODE_MISMATCH',
                'EXPERIENCE_MISMATCH',
                'STALE_MATCH',
                'INACTIVE_JOB'
            )
        );

CREATE INDEX idx_job_matches_user_job_fp
    ON job_matches (user_id, job_id, input_fingerprint);

CREATE INDEX idx_job_matches_user_qual
    ON job_matches (user_id, qualification_status);

CREATE TABLE auto_match_evaluations (
    id                 UUID                     NOT NULL,
    user_id            UUID                     NOT NULL,
    job_id             UUID                     NOT NULL,
    input_fingerprint  VARCHAR(64)              NOT NULL,
    status             VARCHAR(30)              NOT NULL,
    attempt_count      INTEGER                  NOT NULL DEFAULT 0,
    max_attempts       INTEGER                  NOT NULL DEFAULT 3,
    next_retry_at      TIMESTAMP WITH TIME ZONE NULL,
    locked_at          TIMESTAMP WITH TIME ZONE NULL,
    last_error_code    VARCHAR(80)              NULL,
    last_error_summary VARCHAR(500)             NULL,
    skip_reason        VARCHAR(120)             NULL,
    last_match_id      UUID                     NULL,
    last_evaluated_at  TIMESTAMP WITH TIME ZONE NULL,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_auto_match_evaluations PRIMARY KEY (id),
    CONSTRAINT uq_auto_match_eval_user_job UNIQUE (user_id, job_id),
    CONSTRAINT fk_auto_match_eval_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_auto_match_eval_job FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE CASCADE,
    CONSTRAINT fk_auto_match_eval_last_match FOREIGN KEY (last_match_id) REFERENCES job_matches (id) ON DELETE SET NULL,
    CONSTRAINT chk_auto_match_eval_status CHECK (
        status IN (
            'PENDING',
            'PROCESSING',
            'COMPLETED',
            'SKIPPED',
            'RETRY_SCHEDULED',
            'FAILED',
            'SUPERSEDED'
        )
    ),
    CONSTRAINT chk_auto_match_eval_attempts CHECK (attempt_count >= 0 AND max_attempts >= 1)
);

CREATE INDEX idx_auto_match_eval_status_retry
    ON auto_match_evaluations (status, next_retry_at);

CREATE INDEX idx_auto_match_eval_locked_at
    ON auto_match_evaluations (locked_at);

CREATE INDEX idx_auto_match_eval_job_id
    ON auto_match_evaluations (job_id);
