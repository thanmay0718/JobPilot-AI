# Resume Version Management — JobPilot AI

Implemented in **Task 1.17.8.2** using forward-only Flyway migration `V24__add_resume_version_management.sql` (compatible with both PostgreSQL 18 and H2 `MODE=PostgreSQL`).

## Schema Design
- **`resume_collections`**:
  - `id` (UUID PK), `user_id` (FK → `users.id`), `display_name` (`VARCHAR(120) NOT NULL`), `next_version_number` (`INTEGER NOT NULL DEFAULT 2`), audit timestamps.
- **`resumes` extensions**:
  - `collection_id` (UUID FK → `resume_collections.id`, `NOT NULL`)
  - `display_name` (`VARCHAR(120) NOT NULL`)
  - `version_number` (`INTEGER NOT NULL DEFAULT 1`, unique per `(collection_id, version_number)`)
  - `change_notes` (`VARCHAR(1000) NULL`)
- **Migration safety:** Existing resumes each receive their own independent collection (`collection_id = id`, `version_number = 1`, `display_name = SUBSTRING(file_name, 1, 120)`). Independent resumes are **never** merged by filename.

## Key Rules
1. **Monotonic version numbers:** `ResumeService.uploadVersion(...)` locks the `resume_collections` row (`PESSIMISTIC_WRITE`), assigns `next_version_number`, and increments it. Deleted intermediate version numbers are **never** reused (deleting `v2` means the next upload is `v4`).
2. **Primary preservation:** Uploading a new version **never** replaces the current primary resume automatically.
3. **Display name isolation:** `PATCH /api/v1/profile/resume/{id}/rename` updates `display_name` across the collection without altering `file_name`, `storage_key`, or stored bytes.
4. **Concurrent primary selection:** `PUT /api/v1/profile/resume/{id}/primary` locks the user's resumes (`PESSIMISTIC_WRITE`), guaranteeing at most one primary resume per candidate.
5. **Historical snapshot retention:** Restoring an earlier version as primary or renaming a collection leaves existing application snapshots untouched.
