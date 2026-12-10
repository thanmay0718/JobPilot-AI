-- ==============================================================================
-- V9: Match Explanations
-- Tables: match_explanations
-- ==============================================================================

CREATE TABLE match_explanations (
    id                     UUID        NOT NULL,
    job_match_id           UUID        NOT NULL,
    summary                TEXT        NOT NULL,
    matched_skills_summary TEXT        NULL,
    missing_skills_summary TEXT        NULL,
    eligibility_notes      TEXT        NULL,
    created_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_match_explanations PRIMARY KEY (id),
    CONSTRAINT uq_match_explanations_match_id UNIQUE (job_match_id),
    CONSTRAINT fk_match_explanations_match FOREIGN KEY (job_match_id) REFERENCES job_matches (id) ON DELETE CASCADE
);
