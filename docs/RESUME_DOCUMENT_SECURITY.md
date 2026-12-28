# Resume Document Security — JobPilot AI

## Controls Enforced
- **Authenticated binary retrieval:** `apiRequestBlob` (`frontend/src/api/client.ts`) sends `Authorization: Bearer <token>` with single-flight refresh. Zero tokens appear in URL query strings.
- **No public URLs / third-party viewers:** PDFs render locally inside an `iframe` backed by a temporary `URL.createObjectURL(blob)` handle.
- **Race-condition & leak protection:** `ResumesPage.tsx` guards preview requests with a monotonic `previewSeqRef` counter so closing a preview, switching documents, or unmounting invalidates stale in-flight downloads and revokes object URLs immediately.
- **Strict ownership checks:** Every endpoint (`/rename`, `/versions`, `/primary`, `/download`, `/parse`, `/parsed`, `DELETE`) resolves resources scoped to `userId` and returns `404` for cross-user access.
- **Safe filenames & display names:** `displayName` is never used as a storage path; `fileName` is sanitized via `Paths.get(...).getFileName()` on upload.
