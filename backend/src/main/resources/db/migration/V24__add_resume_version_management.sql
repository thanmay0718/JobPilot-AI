-- ==============================================================================
-- V24: Forward-only Resume Collections & Persistent Version Management
-- Compatible with both PostgreSQL 18 and H2 MODE=PostgreSQL.
-- Preserves all existing resumes as independent collections (never merges by filename).
-- ==============================================================================

CREATE TABLE resume_collections (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    next_version_number INTEGER NOT NULL DEFAULT 2,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_resume_collections_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_resume_collections_next_version CHECK (next_version_number >= 1)
);

CREATE INDEX idx_resume_collections_user_id ON resume_collections (user_id);

ALTER TABLE resumes ADD COLUMN collection_id UUID;
ALTER TABLE resumes ADD COLUMN display_name VARCHAR(120);
ALTER TABLE resumes ADD COLUMN version_number INTEGER NOT NULL DEFAULT 1;
ALTER TABLE resumes ADD COLUMN change_notes VARCHAR(1000);

-- Backfill each existing resume into its own independent collection using id = resumes.id
INSERT INTO resume_collections (id, user_id, display_name, next_version_number, created_at, updated_at)
SELECT r.id, r.user_id, SUBSTRING(r.file_name, 1, 120), 2, r.created_at, r.updated_at
FROM resumes r
WHERE NOT EXISTS (
    SELECT 1 FROM resume_collections rc WHERE rc.id = r.id
);

UPDATE resumes
SET collection_id = id,
    display_name = SUBSTRING(file_name, 1, 120),
    version_number = 1
WHERE collection_id IS NULL;

ALTER TABLE resumes ALTER COLUMN collection_id SET NOT NULL;
ALTER TABLE resumes ALTER COLUMN display_name SET NOT NULL;

ALTER TABLE resumes
    ADD CONSTRAINT fk_resumes_collection FOREIGN KEY (collection_id) REFERENCES resume_collections (id);

ALTER TABLE resumes
    ADD CONSTRAINT uq_resumes_collection_version UNIQUE (collection_id, version_number);

ALTER TABLE resumes
    ADD CONSTRAINT chk_resumes_version_number CHECK (version_number >= 1);

CREATE INDEX idx_resumes_collection_id ON resumes (collection_id);
