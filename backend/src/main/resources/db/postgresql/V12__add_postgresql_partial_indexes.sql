-- ==============================================================================
-- V12 (PostgreSQL-specific): Partial Indexes for Job Matching
-- Enforces at most one latest match per (user_id, job_id) while preserving history
-- and optimizes active match feed & stale rescoring queue queries.
-- ==============================================================================

CREATE UNIQUE INDEX uq_job_matches_user_job_latest
    ON job_matches (user_id, job_id)
    WHERE is_latest = TRUE;

CREATE INDEX idx_job_matches_user_latest_score
    ON job_matches (user_id, match_score DESC)
    WHERE is_latest = TRUE;

CREATE INDEX idx_job_matches_stale
    ON job_matches (is_stale)
    WHERE is_stale = TRUE AND is_latest = TRUE;
