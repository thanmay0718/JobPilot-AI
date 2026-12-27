# Frontend Authentication — JobPilot AI

## Overview
Implemented in `Task 1.17.2` using the existing Spring Boot JWT + refresh-token rotation APIs (`POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `POST /api/v1/auth/refresh`, `POST /api/v1/auth/logout`, `GET /api/v1/auth/me`).

## Key Modules
- `frontend/src/api/client.ts` — Same-origin relative `/api` client (proxied by Vite to `http://localhost:8080` in dev; optional `VITE_API_BASE_URL` in production). Includes timeout handling (`AbortController`), structured `ApiErrorResponse` parsing, and single-flight refresh-token rotation (`runSingleFlightRefresh`) preventing concurrent refresh storms and infinite loops.
- `frontend/src/auth/AuthContext.tsx` — In-memory session state (`accessToken`, `refreshToken`, `user`, `onboardingStatus`) guarded by a monotonic `generationRef` counter so late in-flight responses never restore a logged-out session.

## Security & Session Persistence Limitations
- **Zero browser storage persistence:** Access and refresh tokens are **never** written to `localStorage`, `sessionStorage`, `IndexedDB`, URLs, or frontend logs.
- **Page reload behavior:** Under the current JSON-token backend contract, reloading the browser tab clears the in-memory session and redirects to `/login`. All completed onboarding progress is persisted on the server (PostgreSQL) so returning users immediately resume where they left off.
- **Future enhancement:** Supporting persistent sessions across reloads securely requires backend-managed `HttpOnly`, `Secure`, `SameSite` cookies (not introduced in Task 1.17.2 without explicit approval).
