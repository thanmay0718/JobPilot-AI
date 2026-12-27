-- ==============================================================================
-- V20: Notification Orchestration, Scheduling & Duplicate Prevention (Task 1.12)
-- Forward-only migration preserving V1-V19 immutability.
-- Reuses existing notification_preferences, notifications, and
-- notification_delivery_logs tables.
-- ==============================================================================

ALTER TABLE notifications
    ADD COLUMN job_id UUID NULL;

ALTER TABLE notifications
    ADD COLUMN in_app_visible BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE notifications
    ADD COLUMN payload_json TEXT NULL;

ALTER TABLE notifications
    ADD CONSTRAINT fk_notifications_job
        FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE SET NULL;

CREATE INDEX idx_notifications_user_visible_created
    ON notifications (user_id, in_app_visible, created_at DESC);

CREATE INDEX idx_notifications_user_job
    ON notifications (user_id, job_id);

ALTER TABLE notification_delivery_logs
    ADD COLUMN scheduled_for TIMESTAMP WITH TIME ZONE NULL;

ALTER TABLE notification_delivery_logs
    ADD COLUMN cancelled_reason VARCHAR(120) NULL;

ALTER TABLE notification_delivery_logs
    DROP CONSTRAINT chk_notif_delivery_status;

ALTER TABLE notification_delivery_logs
    ADD CONSTRAINT chk_notif_delivery_status CHECK (
        delivery_status IN (
            'PENDING',
            'DEFERRED',
            'SENT',
            'FAILED',
            'RETRY_SCHEDULED',
            'DEAD_LETTER',
            'CANCELLED'
        )
    );

CREATE UNIQUE INDEX uq_notification_delivery_notif_channel
    ON notification_delivery_logs (notification_id, channel);

CREATE INDEX idx_notif_delivery_status_sched
    ON notification_delivery_logs (delivery_status, scheduled_for);
