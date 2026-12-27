# Frontend Job Discovery (`/discover`) — JobPilot AI

Implemented in `Stage B — Task 1.17.4` inside the authenticated `AppShell`.

## Capabilities
- **Discovery Views:** `All Active` (`GET /api/v1/jobs`), `Eligible for Me` (`GET /api/v1/jobs/eligible`), and `Qualified` (`GET /api/v1/matches?qualifiedOnly=true`).
- **Debounced Search:** 300ms debounced search with stale-response cancellation (`reqSeq`).
- **Expandable Filters:** Location, Work Mode (`REMOTE`/`HYBRID`/`ONSITE`), Employment Type (`FULL_TIME`/`INTERNSHIP`/`PART_TIME`/`CONTRACT`), Date Posted window (`24h`/`3d`/`7d`/`14d`/`30d`), and Fresher Friendly (`0–1 yr`).
- **Preloaded Enrichment (Zero N+1):** Saved job IDs and latest non-stale match summaries are fetched once on mount rather than per job card.
- **Compact Preview Panel:** Displays `MatchRing`, matched/missing required skills (`skills.matchedRequired`/`skills.missingRequired`), sanitized plain-text description (`white-space: pre-line`), Save/Unsave toggle with optimistic rollback on failure, and external **View official posting** link (never auto-submits or marks applied).
- **Providers:** Greenhouse, Ashby, and Lever only.
