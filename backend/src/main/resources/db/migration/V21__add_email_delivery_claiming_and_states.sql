-- ==============================================================================
-- V21: Gmail Delivery Claiming, Lease Locking & Ambiguous Outcome State (Task 1.13)
-- Forward-only migration preserving V1-V20 immutability.
-- ==============================================================================

ALTER TABLE notification_delivery_logs
    ADD COLUMN locked_at TIMESTAMP WITH TIME ZONE NULL;

ALTER TABLE notification_delivery_logs
    ADD COLUMN locked_by VARCHAR(100) NULL;

ALTER TABLE notification_delivery_logs
    ADD COLUMN submission_started_at TIMESTAMP WITH TIME ZONE NULL;

ALTER TABLE notification_delivery_logs
    DROP CONSTRAINT chk_notif_delivery_status;

ALTER TABLE notification_delivery_logs
    ADD CONSTRAINT chk_notif_delivery_status CHECK (
        delivery_status IN (
            'PENDING',
            'DEFERRED',
            'PROCESSING',
            'SENT',
            'FAILED',
            'RETRY_SCHEDULED',
            'UNKNOWN_OUTCOME',
            'DEAD_LETTER',
            'CANCELLED'
        )
    );

CREATE INDEX idx_notif_delivery_claim
    ON notification_delivery_logs (channel, delivery_status, next_retry_at);

CREATE INDEX idx_notif_delivery_locked
    ON notification_delivery_logs (delivery_status, locked_at);
