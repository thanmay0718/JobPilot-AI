-- ==============================================================================
-- V10: Application Tracking
-- Tables: applications, application_events
-- ==============================================================================

CREATE TABLE applications (
    id               UUID          NOT NULL,
    user_id          UUID          NOT NULL,
    job_id           UUID          NOT NULL,
    job_match_id     UUID          NULL,
    application_url  VARCHAR(1000) NOT NULL,
    status           VARCHAR(30)   NOT NULL DEFAULT 'PENDING_APPROVAL',
    user_approved_at TIMESTAMP WITH TIME ZONE   NULL,
    applied_at       TIMESTAMP WITH TIME ZONE   NULL,
    notes            TEXT          NULL,
    created_at       TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMP WITH TIME ZONE   NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_applications PRIMARY KEY (id),
    CONSTRAINT uq_applications_user_job UNIQUE (user_id, job_id),
    CONSTRAINT fk_applications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_applications_job FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE RESTRICT,
    CONSTRAINT fk_applications_job_match FOREIGN KEY (job_match_id) REFERENCES job_matches (id) ON DELETE SET NULL,
    CONSTRAINT chk_applications_status CHECK (
        status IN (
            'PENDING_APPROVAL',
            'APPROVED',
            'SKIPPED',
            'SUBMITTED',
            'INTERVIEW',
            'OFFER',
            'REJECTED',
            'WITHDRAWN'
        )
    )
);

CREATE INDEX idx_applications_user_status ON applications (user_id, status);
CREATE INDEX idx_applications_job_id ON applications (job_id);

CREATE TABLE application_events (
    id             UUID        NOT NULL,
    application_id UUID        NOT NULL,
    from_status    VARCHAR(30) NULL,
    to_status      VARCHAR(30) NOT NULL,
    actor_type     VARCHAR(20) NOT NULL,
    actor_user_id  UUID        NULL,
    comment        TEXT        NULL,
    occurred_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_application_events PRIMARY KEY (id),
    CONSTRAINT fk_application_events_application FOREIGN KEY (application_id) REFERENCES applications (id) ON DELETE CASCADE,
    CONSTRAINT fk_application_events_actor_user FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT chk_application_events_actor_type CHECK (actor_type IN ('USER', 'SYSTEM')),
    CONSTRAINT chk_application_events_to_status CHECK (
        to_status IN (
            'PENDING_APPROVAL',
            'APPROVED',
            'SKIPPED',
            'SUBMITTED',
            'INTERVIEW',
            'OFFER',
            'REJECTED',
            'WITHDRAWN'
        )
    )
);

CREATE INDEX idx_app_events_app_occurred ON application_events (application_id, occurred_at);
