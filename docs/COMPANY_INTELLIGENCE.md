# Company Intelligence — JobPilot AI

Implemented in **Task 1.17.10** as a strictly authenticated, read-only candidate workspace (`GET /api/v1/companies/*` + lazy-loaded `CompaniesPage.tsx`).

## Principles
- Shows **only** active, `VERIFIED` companies (`PENDING_VERIFICATION`, `REJECTED`, and `active = false` return `404`).
- Never exposes internal discovery metadata (`discoveryPriority`, `sourceProvenance`, `manualOverride`, `careersCheckNotes`).
- Never fabricates company ratings, employee reviews, headcount, compensation ranges, or external logos (uses clean initials fallback).
- Combined job-level filters require a **single** active opening to satisfy all selected criteria together (no cross-job qualification).
- Skill intelligence and best match scores use **only** latest non-stale active matches (`latest = true AND stale = false AND job.status = ACTIVE`).
- Personal application history is strictly scoped to the authenticated candidate (`CustomUserDetails`).
