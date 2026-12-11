-- =====================================================================
-- V16: Job Collection Infrastructure (Task 1.7)
-- Forward-only. V1-V15 are immutable.
-- Adds:
--   1. job_collection_runs  : per-source collection run observability
--   2. job_source_records   : raw payload preservation, processing state,
--                             run linkage, dedup decision audit trail
--   3. jobs                 : employment_type CHECK extension
--                             (PART_TIME / TEMPORARY / UNKNOWN)
-- H2 (MODE=PostgreSQL) compatible: TEXT columns, portable
-- TIMESTAMP WITH TIME ZONE spelling, standard constraint DDL.
-- =====================================================================

-- ---------------------------------------------------------------------------
-- 1. Collection runs
-- ---------------------------------------------------------------------------
CREATE TABLE job_collection_runs (
    id                    UUID                      NOT NULL,
    job_source_id         UUID                      NOT NULL,
    trigger_type          VARCHAR(20)               NOT NULL DEFAULT 'MANUAL',
    status                VARCHAR(20)               NOT NULL DEFAULT 'RUNNING',
    started_at            TIMESTAMP WITH TIME ZONE  NOT NULL,
    finished_at           TIMESTAMP WITH TIME ZONE  NULL,
    records_collected     INTEGER                   NOT NULL DEFAULT 0,
    records_created       INTEGER                   NOT NULL DEFAULT 0,
    records_updated       INTEGER                   NOT NULL DEFAULT 0,
    records_failed        INTEGER                   NOT NULL DEFAULT 0,
    duplicates_flagged    INTEGER                   NOT NULL DEFAULT 0,
    new_jobs              INTEGER                   NOT NULL DEFAULT 0,
    reposted_jobs         INTEGER                   NOT NULL DEFAULT 0,
    records_marked_inactive INTEGER                 NOT NULL DEFAULT 0,
    error_category        VARCHAR(60)               NULL,
    error_summary         VARCHAR(1000)             NULL,
    created_at            TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at            TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_job_collection_runs PRIMARY KEY (id),
    CONSTRAINT fk_job_collection_runs_job_source FOREIGN KEY (job_source_id) REFERENCES job_sources (id) ON DELETE CASCADE,
    CONSTRAINT chk_job_collection_runs_trigger CHECK (trigger_type IN ('MANUAL', 'SCHEDULED')),
    CONSTRAINT chk_job_collection_runs_status CHECK (status IN ('RUNNING', 'COMPLETED', 'PARTIAL', 'FAILED')),
    CONSTRAINT chk_job_collection_runs_records_collected CHECK (records_collected >= 0),
    CONSTRAINT chk_job_collection_runs_records_created CHECK (records_created >= 0),
    CONSTRAINT chk_job_collection_runs_records_updated CHECK (records_updated >= 0),
    CONSTRAINT chk_job_collection_runs_records_failed CHECK (records_failed >= 0),
    CONSTRAINT chk_job_collection_runs_duplicates CHECK (duplicates_flagged >= 0),
    CONSTRAINT chk_job_collection_runs_new_jobs CHECK (new_jobs >= 0),
    CONSTRAINT chk_job_collection_runs_reposted CHECK (reposted_jobs >= 0),
    CONSTRAINT chk_job_collection_runs_inactive CHECK (records_marked_inactive >= 0)
);

CREATE INDEX idx_job_collection_runs_source_started ON job_collection_runs (job_source_id, started_at DESC);
CREATE INDEX idx_job_collection_runs_status ON job_collection_runs (status);

-- ---------------------------------------------------------------------------
-- 2. job_source_records extensions (raw-first ingestion + processing state)
-- ---------------------------------------------------------------------------
ALTER TABLE job_source_records ADD COLUMN raw_payload TEXT;
UPDATE job_source_records SET raw_payload = '' WHERE raw_payload IS NULL;
ALTER TABLE job_source_records ALTER COLUMN raw_payload SET NOT NULL;

ALTER TABLE job_source_records ADD COLUMN processing_status VARCHAR(20) NOT NULL DEFAULT 'PENDING';
ALTER TABLE job_source_records ADD COLUMN processing_error_category VARCHAR(60) NULL;
ALTER TABLE job_source_records ADD COLUMN dedup_decision VARCHAR(40) NULL;
ALTER TABLE job_source_records ADD COLUMN dedup_evidence VARCHAR(1000) NULL;
ALTER TABLE job_source_records ADD COLUMN collection_run_id UUID NULL;

ALTER TABLE job_source_records ADD CONSTRAINT chk_job_source_records_processing_status CHECK (processing_status IN ('PENDING', 'PROCESSED', 'FAILED'));
ALTER TABLE job_source_records ADD CONSTRAINT chk_job_source_records_dedup_decision CHECK (dedup_decision IS NULL OR dedup_decision IN (
    'NEW_JOB',
    'EXISTING_JOB_UPDATED',
    'SAME_SOURCE_OBSERVATION',
    'POSSIBLE_DUPLICATE',
    'REPOSTED_JOB',
    'MANUAL_REVIEW_REQUIRED'
));

ALTER TABLE job_source_records ADD CONSTRAINT fk_job_source_records_collection_run FOREIGN KEY (collection_run_id) REFERENCES job_collection_runs (id) ON DELETE SET NULL;

CREATE INDEX idx_job_source_records_collection_run ON job_source_records (collection_run_id);
CREATE INDEX idx_job_source_records_processing_status ON job_source_records (processing_status);

-- ---------------------------------------------------------------------------
-- 3. jobs.employment_type CHECK extension (additive, backward compatible)
-- ---------------------------------------------------------------------------
ALTER TABLE jobs DROP CONSTRAINT chk_jobs_employment_type;
ALTER TABLE jobs ADD CONSTRAINT chk_jobs_employment_type CHECK (employment_type IN (
    'FULL_TIME',
    'PART_TIME',
    'INTERNSHIP',
    'CONTRACT',
    'TEMPORARY',
    'GET_PROGRAM',
    'UNKNOWN'
));
