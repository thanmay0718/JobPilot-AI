-- ==============================================================================
-- V13: Refresh Token Family and Replacement Tracking for Rotation & Reuse Detection
-- ==============================================================================

ALTER TABLE refresh_tokens
    ADD COLUMN token_family_id UUID NOT NULL;

ALTER TABLE refresh_tokens
    ADD COLUMN replaced_by_token_id UUID NULL;

ALTER TABLE refresh_tokens
    ADD CONSTRAINT fk_refresh_tokens_replaced_by
        FOREIGN KEY (replaced_by_token_id) REFERENCES refresh_tokens (id) ON DELETE SET NULL;

CREATE INDEX idx_refresh_tokens_family_id ON refresh_tokens (token_family_id);
