-- V23: Secure email verification tokens (digest-only) and extensible custom preferred roles

CREATE TABLE email_verification_tokens (
    id              UUID         NOT NULL,
    user_id         UUID         NOT NULL,
    email_snapshot  VARCHAR(255) NOT NULL,
    token_hash      CHAR(64)     NOT NULL,
    expires_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at         TIMESTAMP WITH TIME ZONE,
    invalidated_at  TIMESTAMP WITH TIME ZONE,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_email_verification_tokens PRIMARY KEY (id),
    CONSTRAINT fk_email_verif_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_email_verif_token_hash UNIQUE (token_hash)
);

CREATE INDEX idx_email_verif_user_created ON email_verification_tokens (user_id, created_at DESC);

ALTER TABLE preferred_roles
    ADD COLUMN custom_role_label VARCHAR(120);

ALTER TABLE preferred_roles
    DROP CONSTRAINT uq_preferred_roles_user_role;

ALTER TABLE preferred_roles
    ALTER COLUMN role_category DROP NOT NULL;

ALTER TABLE preferred_roles
    ADD CONSTRAINT chk_preferred_roles_identity
    CHECK (role_category IS NOT NULL OR (custom_role_label IS NOT NULL AND LENGTH(TRIM(custom_role_label)) > 0));
