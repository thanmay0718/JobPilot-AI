-- ==============================================================================
-- V18: Explainable Resume-to-Job Matching Metadata & Confidence
-- Adds forward-only confidence, data completeness, resume provenance, and
-- structured explanation JSON columns while preserving V1-V17 immutability.
-- ==============================================================================

ALTER TABLE job_matches
    ADD COLUMN confidence_level VARCHAR(20) NOT NULL DEFAULT 'LOW';

ALTER TABLE job_matches
    ADD COLUMN data_completeness_score NUMERIC(5, 2) NOT NULL DEFAULT 0;

ALTER TABLE job_matches
    ADD COLUMN resume_id UUID NULL;

ALTER TABLE job_matches
    ADD COLUMN resume_parse_result_id UUID NULL;

ALTER TABLE job_matches
    ADD CONSTRAINT fk_job_matches_resume
        FOREIGN KEY (resume_id) REFERENCES resumes (id) ON DELETE SET NULL;

ALTER TABLE job_matches
    ADD CONSTRAINT fk_job_matches_resume_parse_result
        FOREIGN KEY (resume_parse_result_id) REFERENCES resume_parse_results (id) ON DELETE SET NULL;

ALTER TABLE job_matches
    ADD CONSTRAINT chk_job_matches_confidence_level
        CHECK (confidence_level IN ('HIGH', 'MEDIUM', 'LOW'));

ALTER TABLE job_matches
    ADD CONSTRAINT chk_job_matches_completeness_score
        CHECK (data_completeness_score BETWEEN 0 AND 100);

ALTER TABLE match_explanations
    ADD COLUMN details_json TEXT NULL;
