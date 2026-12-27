-- ==============================================================================
-- V22: Application Tracking, Saved Jobs, Interviews, Recruiters & Offers (Task 1.16)
-- Forward-only migration preserving V1-V21 immutability.
-- ==============================================================================

-- 1. Extend applications with resume tracking, follow-up, and historical snapshots
ALTER TABLE applications
    ADD COLUMN resume_id UUID NULL;

ALTER TABLE applications
    ADD COLUMN application_source VARCHAR(40) NOT NULL DEFAULT 'MANUAL';

ALTER TABLE applications
    ADD COLUMN reference_number VARCHAR(120) NULL;

ALTER TABLE applications
    ADD COLUMN follow_up_date DATE NULL;

ALTER TABLE applications
    ADD COLUMN rejection_reason VARCHAR(500) NULL;

ALTER TABLE applications
    ADD COLUMN withdrawal_reason VARCHAR(500) NULL;

ALTER TABLE applications
    ADD COLUMN snapshot_job_title VARCHAR(255) NULL;

ALTER TABLE applications
    ADD COLUMN snapshot_company_name VARCHAR(255) NULL;

ALTER TABLE applications
    ADD COLUMN snapshot_location VARCHAR(255) NULL;

ALTER TABLE applications
    ADD COLUMN snapshot_match_score NUMERIC(5, 2) NULL;

ALTER TABLE applications
    ADD COLUMN snapshot_matched_skills TEXT NULL;

ALTER TABLE applications
    ADD COLUMN snapshot_missing_skills TEXT NULL;

ALTER TABLE applications
    ADD COLUMN snapshot_resume_name VARCHAR(255) NULL;

ALTER TABLE applications
    ADD CONSTRAINT fk_applications_resume
        FOREIGN KEY (resume_id) REFERENCES resumes (id) ON DELETE SET NULL;

ALTER TABLE applications
    DROP CONSTRAINT chk_applications_status;

ALTER TABLE applications
    ADD CONSTRAINT chk_applications_status CHECK (
        status IN (
            'PENDING_APPROVAL',
            'APPROVED',
            'SKIPPED',
            'SUBMITTED',
            'UNDER_REVIEW',
            'SHORTLISTED',
            'ASSESSMENT',
            'INTERVIEW',
            'OFFER',
            'OFFER_ACCEPTED',
            'OFFER_DECLINED',
            'REJECTED',
            'WITHDRAWN'
        )
    );

ALTER TABLE application_events
    DROP CONSTRAINT chk_application_events_to_status;

ALTER TABLE application_events
    ADD CONSTRAINT chk_application_events_to_status CHECK (
        to_status IN (
            'PENDING_APPROVAL',
            'APPROVED',
            'SKIPPED',
            'SUBMITTED',
            'UNDER_REVIEW',
            'SHORTLISTED',
            'ASSESSMENT',
            'INTERVIEW',
            'OFFER',
            'OFFER_ACCEPTED',
            'OFFER_DECLINED',
            'REJECTED',
            'WITHDRAWN'
        )
    );

CREATE INDEX idx_applications_user_updated ON applications (user_id, updated_at DESC);
CREATE INDEX idx_applications_user_applied ON applications (user_id, applied_at DESC);

-- 2. Saved jobs / bookmarks (independent of application status)
CREATE TABLE saved_jobs (
    id         UUID                     NOT NULL,
    user_id    UUID                     NOT NULL,
    job_id     UUID                     NOT NULL,
    notes      TEXT                     NULL,
    saved_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_saved_jobs PRIMARY KEY (id),
    CONSTRAINT uq_saved_jobs_user_job UNIQUE (user_id, job_id),
    CONSTRAINT fk_saved_jobs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_saved_jobs_job FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE RESTRICT
);

CREATE INDEX idx_saved_jobs_user_saved_at ON saved_jobs (user_id, saved_at DESC);

-- 3. Assessments and interview rounds
CREATE TABLE application_interview_rounds (
    id                UUID                     NOT NULL,
    application_id    UUID                     NOT NULL,
    round_number      INTEGER                  NOT NULL,
    round_type        VARCHAR(40)              NOT NULL,
    title             VARCHAR(200)             NOT NULL,
    status            VARCHAR(30)              NOT NULL DEFAULT 'SCHEDULED',
    mode              VARCHAR(20)              NOT NULL DEFAULT 'ONLINE',
    scheduled_at      TIMESTAMP WITH TIME ZONE NULL,
    timezone          VARCHAR(64)              NOT NULL DEFAULT 'Asia/Kolkata',
    duration_minutes  INTEGER                  NULL,
    meeting_url       VARCHAR(1000)            NULL,
    location          VARCHAR(255)             NULL,
    interviewer_name  VARCHAR(150)             NULL,
    preparation_notes TEXT                     NULL,
    feedback          TEXT                     NULL,
    result            VARCHAR(30)              NULL,
    completed_at      TIMESTAMP WITH TIME ZONE NULL,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_app_interview_rounds PRIMARY KEY (id),
    CONSTRAINT fk_app_interview_rounds_app FOREIGN KEY (application_id) REFERENCES applications (id) ON DELETE CASCADE,
    CONSTRAINT chk_app_interview_round_num CHECK (round_number >= 1),
    CONSTRAINT chk_app_interview_status CHECK (
        status IN ('SCHEDULED', 'RESCHEDULED', 'COMPLETED', 'PASSED', 'FAILED', 'CANCELLED', 'RESULT_PENDING')
    ),
    CONSTRAINT chk_app_interview_mode CHECK (mode IN ('ONLINE', 'OFFLINE', 'TELEPHONE')),
    CONSTRAINT chk_app_interview_duration CHECK (duration_minutes IS NULL OR duration_minutes > 0)
);

CREATE INDEX idx_app_interview_rounds_app ON application_interview_rounds (application_id, round_number);
CREATE INDEX idx_app_interview_rounds_sched ON application_interview_rounds (status, scheduled_at);

-- 4. Private recruiter contacts per application
CREATE TABLE application_recruiters (
    id                UUID         NOT NULL,
    application_id    UUID         NOT NULL,
    name              VARCHAR(150) NOT NULL,
    designation       VARCHAR(150) NULL,
    company           VARCHAR(150) NULL,
    email             VARCHAR(255) NULL,
    phone_number      VARCHAR(40)  NULL,
    profile_url       VARCHAR(500) NULL,
    last_contacted_at DATE         NULL,
    follow_up_date    DATE         NULL,
    notes             TEXT         NULL,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_app_recruiters PRIMARY KEY (id),
    CONSTRAINT uq_app_recruiters_app UNIQUE (application_id),
    CONSTRAINT fk_app_recruiters_app FOREIGN KEY (application_id) REFERENCES applications (id) ON DELETE CASCADE
);

-- 5. Offer details and candidate decision per application
CREATE TABLE application_offers (
    id                   UUID           NOT NULL,
    application_id       UUID           NOT NULL,
    received_date        DATE           NULL,
    offered_designation  VARCHAR(200)   NULL,
    employment_type      VARCHAR(40)    NULL,
    work_location        VARCHAR(200)   NULL,
    work_mode            VARCHAR(20)    NULL,
    joining_date         DATE           NULL,
    response_deadline    DATE           NULL,
    annual_compensation  NUMERIC(14, 2) NULL,
    fixed_compensation   NUMERIC(14, 2) NULL,
    variable_comp        NUMERIC(14, 2) NULL,
    internship_stipend   NUMERIC(14, 2) NULL,
    currency             VARCHAR(3)     NOT NULL DEFAULT 'INR',
    decision             VARCHAR(30)    NOT NULL DEFAULT 'PENDING',
    decision_date        DATE           NULL,
    notes                TEXT           NULL,
    created_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_app_offers PRIMARY KEY (id),
    CONSTRAINT uq_app_offers_app UNIQUE (application_id),
    CONSTRAINT fk_app_offers_app FOREIGN KEY (application_id) REFERENCES applications (id) ON DELETE CASCADE,
    CONSTRAINT chk_app_offers_decision CHECK (decision IN ('PENDING', 'ACCEPTED', 'DECLINED')),
    CONSTRAINT chk_app_offers_amounts CHECK (
        (annual_compensation IS NULL OR annual_compensation >= 0)
        AND (fixed_compensation IS NULL OR fixed_compensation >= 0)
        AND (variable_comp IS NULL OR variable_comp >= 0)
        AND (internship_stipend IS NULL OR internship_stipend >= 0)
    )
);
