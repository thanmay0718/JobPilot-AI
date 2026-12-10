-- ==============================================================================
-- V14: Candidate Profile Location, Onboarding State, and Education/Project Details
-- ==============================================================================

ALTER TABLE user_profiles
    ADD COLUMN current_city VARCHAR(100) NULL;

ALTER TABLE user_profiles
    ADD COLUMN current_state VARCHAR(100) NULL;

ALTER TABLE user_profiles
    ADD COLUMN current_country VARCHAR(100) NULL;

ALTER TABLE user_profiles
    ADD COLUMN onboarding_completed BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE user_profiles
    ADD COLUMN onboarding_completed_at TIMESTAMP WITH TIME ZONE NULL;

ALTER TABLE educations
    ADD COLUMN description TEXT NULL;

ALTER TABLE projects
    ADD COLUMN is_current BOOLEAN NOT NULL DEFAULT FALSE;
