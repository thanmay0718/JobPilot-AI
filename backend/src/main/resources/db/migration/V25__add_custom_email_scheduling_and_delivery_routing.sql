-- ==============================================================================
-- V25: Persistent Custom Email Scheduling & Independent Delivery Routing
-- Compatible with both PostgreSQL 18 and H2 MODE=PostgreSQL.
-- Preserves all existing notification_preferences and delivery logs.
-- ==============================================================================

ALTER TABLE notification_preferences ADD COLUMN delivery_mode VARCHAR(30) NOT NULL DEFAULT 'HYBRID';
ALTER TABLE notification_preferences ADD COLUMN selected_days VARCHAR(64) NOT NULL DEFAULT 'MON,TUE,WED,THU,FRI,SAT,SUN';
ALTER TABLE notification_preferences ADD COLUMN delivery_times VARCHAR(32) NOT NULL DEFAULT '09:00';
ALTER TABLE notification_preferences ADD COLUMN digest_size SMALLINT NOT NULL DEFAULT 5;
ALTER TABLE notification_preferences ADD COLUMN instant_min_match_score SMALLINT NOT NULL DEFAULT 90;
ALTER TABLE notification_preferences ADD COLUMN max_immediate_per_day SMALLINT NOT NULL DEFAULT 2;
ALTER TABLE notification_preferences ADD COLUMN max_digests_per_day SMALLINT NOT NULL DEFAULT 2;
ALTER TABLE notification_preferences ADD COLUMN paused BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE notification_preferences ADD COLUMN next_execution_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE notification_preferences ADD COLUMN last_successful_delivery_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE notification_preferences ADD COLUMN last_attempt_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE notification_preferences ADD COLUMN schedule_version INTEGER NOT NULL DEFAULT 1;

-- Backfill delivery_mode from legacy flags without altering user intent.
UPDATE notification_preferences
   SET delivery_mode = CASE
       WHEN email_enabled = FALSE THEN 'EMAIL_DISABLED'
       WHEN immediate_enabled = FALSE THEN 'DAILY_DIGEST'
       ELSE 'HYBRID'
   END;

ALTER TABLE notification_preferences
    ADD CONSTRAINT chk_notif_prefs_delivery_mode CHECK (
        delivery_mode IN ('INSTANT', 'DAILY_DIGEST', 'CUSTOM_SCHEDULE', 'HYBRID', 'EMAIL_DISABLED')
    );

ALTER TABLE notification_preferences
    ADD CONSTRAINT chk_notif_prefs_digest_size CHECK (digest_size IN (3, 5, 10));

ALTER TABLE notification_preferences
    ADD CONSTRAINT chk_notif_prefs_instant_score CHECK (instant_min_match_score BETWEEN 0 AND 100);

ALTER TABLE notification_preferences
    ADD CONSTRAINT chk_notif_prefs_max_immediate CHECK (max_immediate_per_day BETWEEN 0 AND 10);

ALTER TABLE notification_preferences
    ADD CONSTRAINT chk_notif_prefs_max_digests CHECK (max_digests_per_day BETWEEN 0 AND 5);

ALTER TABLE notification_preferences
    ADD CONSTRAINT chk_notif_prefs_schedule_version CHECK (schedule_version >= 1);

CREATE INDEX idx_notif_prefs_next_exec
    ON notification_preferences (next_execution_at);

-- Independent delivery route accounting on notification_delivery_logs
ALTER TABLE notification_delivery_logs ADD COLUMN delivery_route VARCHAR(30) NOT NULL DEFAULT 'INSTANT';
ALTER TABLE notification_delivery_logs ADD COLUMN logical_digest_id UUID;

-- Backfill existing transactional SYSTEM_ALERT emails so they are never counted against job-alert caps.
UPDATE notification_delivery_logs d
   SET delivery_route = 'TRANSACTIONAL'
 WHERE EXISTS (
     SELECT 1 FROM notifications n
      WHERE n.id = d.notification_id
        AND n.notification_type = 'SYSTEM_ALERT'
 );

ALTER TABLE notification_delivery_logs
    ADD CONSTRAINT chk_delivery_logs_route CHECK (
        delivery_route IN ('INSTANT', 'DIGEST', 'TRANSACTIONAL')
    );

CREATE INDEX idx_delivery_logs_route_status
    ON notification_delivery_logs (channel, delivery_route, delivery_status, scheduled_for);

CREATE INDEX idx_delivery_logs_digest_id
    ON notification_delivery_logs (logical_digest_id);
