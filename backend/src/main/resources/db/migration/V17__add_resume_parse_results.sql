-- =====================================================================
-- V17: Resume Parse Results (Task 1.9)
-- Forward-only. V1-V16 are immutable.
-- Stores structured resume parsing output separately from candidate-entered
-- profile tables (user_profiles, educations, work_experiences, projects, user_skills).
-- H2 (MODE=PostgreSQL) compatible: TEXT columns, portable TIMESTAMP WITH TIME ZONE.
-- =====================================================================

CREATE TABLE resume_parse_results (
    id                         UUID                      NOT NULL,
    resume_id                  UUID                      NOT NULL,
    parser_version             VARCHAR(50)               NOT NULL,
    parse_status               VARCHAR(30)               NOT NULL,
    detected_format            VARCHAR(20)               NOT NULL,
    overall_confidence         VARCHAR(20)               NULL,
    total_experience_months    INTEGER                   NULL,
    experience_duration_status VARCHAR(20)               NOT NULL DEFAULT 'UNKNOWN',
    parsed_payload_json        TEXT                      NULL,
    warnings_json              TEXT                      NULL,
    error_code                 VARCHAR(60)               NULL,
    error_summary              VARCHAR(500)              NULL,
    parsed_at                  TIMESTAMP WITH TIME ZONE  NOT NULL,
    created_at                 TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at                 TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_resume_parse_results PRIMARY KEY (id),
    CONSTRAINT uq_resume_parse_results_resume_id UNIQUE (resume_id),
    CONSTRAINT fk_resume_parse_results_resume FOREIGN KEY (resume_id) REFERENCES resumes (id) ON DELETE CASCADE,
    CONSTRAINT chk_resume_parse_results_status CHECK (parse_status IN ('PARSED', 'FAILED')),
    CONSTRAINT chk_resume_parse_results_duration_status CHECK (experience_duration_status IN ('COMPUTED', 'PARTIAL', 'UNKNOWN')),
    CONSTRAINT chk_resume_parse_results_exp_months CHECK (total_experience_months IS NULL OR total_experience_months >= 0)
);
