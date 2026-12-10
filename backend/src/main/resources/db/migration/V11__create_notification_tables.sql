-- ==============================================================================
-- V11: Notification Foundation
-- Tables: notification_preferences, notifications, notification_delivery_logs
-- ==============================================================================

CREATE TABLE notification_preferences (
    id                UUID        NOT NULL,
    user_id           UUID        NOT NULL,
    timezone          VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
    email_enabled     BOOLEAN     NOT NULL DEFAULT TRUE,
    whatsapp_enabled  BOOLEAN     NOT NULL DEFAULT FALSE,
    in_app_enabled    BOOLEAN     NOT NULL DEFAULT TRUE,
    immediate_enabled BOOLEAN   NOT NULL DEFAULT TRUE,
    min_match_score   SMALLINT    NOT NULL DEFAULT 75,
    quiet_hours_start TIME        NULL,
    quiet_hours_end   TIME        NULL,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_notification_preferences PRIMARY KEY (id),
    CONSTRAINT uq_notification_prefs_user_id UNIQUE (user_id),
    CONSTRAINT fk_notification_prefs_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_notification_prefs_min_score CHECK (min_match_score BETWEEN 0 AND 100)
);

CREATE TABLE notifications (
    id                UUID         NOT NULL,
    user_id           UUID         NOT NULL,
    job_match_id      UUID         NULL,
    notification_type VARCHAR(40)  NOT NULL,
    title             VARCHAR(200) NOT NULL,
    body              TEXT         NOT NULL,
    is_read           BOOLEAN      NOT NULL DEFAULT FALSE,
    read_at           TIMESTAMP WITH TIME ZONE  NULL,
    idempotency_key   VARCHAR(120) NOT NULL,
    created_at        TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT uq_notifications_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_notifications_job_match FOREIGN KEY (job_match_id) REFERENCES job_matches (id) ON DELETE SET NULL,
    CONSTRAINT chk_notifications_type CHECK (
        notification_type IN ('JOB_MATCH_ALERT', 'APPLICATION_UPDATE', 'SYSTEM_ALERT')
    )
);

CREATE INDEX idx_notifications_user_unread ON notifications (user_id, is_read, created_at DESC);

CREATE TABLE notification_delivery_logs (
    id                  UUID         NOT NULL,
    notification_id     UUID         NOT NULL,
    channel             VARCHAR(20)  NOT NULL,
    delivery_status     VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    attempt_count       SMALLINT     NOT NULL DEFAULT 0,
    max_attempts        SMALLINT     NOT NULL DEFAULT 3,
    next_retry_at       TIMESTAMP WITH TIME ZONE  NULL,
    provider_message_id VARCHAR(255) NULL,
    error_code          VARCHAR(60)  NULL,
    error_message       TEXT         NULL,
    idempotency_key     VARCHAR(150) NOT NULL,
    sent_at             TIMESTAMP WITH TIME ZONE  NULL,
    created_at          TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_notification_delivery_logs PRIMARY KEY (id),
    CONSTRAINT uq_notification_delivery_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT fk_notification_delivery_notification FOREIGN KEY (notification_id) REFERENCES notifications (id) ON DELETE CASCADE,
    CONSTRAINT chk_notif_delivery_channel CHECK (channel IN ('EMAIL', 'WHATSAPP', 'IN_APP')),
    CONSTRAINT chk_notif_delivery_status CHECK (
        delivery_status IN ('PENDING', 'SENT', 'FAILED', 'RETRY_SCHEDULED', 'DEAD_LETTER')
    ),
    CONSTRAINT chk_notif_delivery_attempt_count CHECK (attempt_count >= 0),
    CONSTRAINT chk_notif_delivery_max_attempts CHECK (max_attempts >= 1)
);

CREATE INDEX idx_notif_delivery_retry ON notification_delivery_logs (delivery_status, next_retry_at);
