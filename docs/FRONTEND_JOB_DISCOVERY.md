# Frontend Job Discovery (`/discover`) — JobPilot AI

Implemented in `Stage B — Task 1.17.4` inside the authenticated `AppShell`.

## Capabilities
- **Jobs on the map** opens under All Active. Select a marker, highlighted country or country row, then narrow to a city. World view clears the map selection. Remote and unspecified locations have separate controls. Show jobs opens the results and Show more reveals additional rows.
- The map reads every filtered API page in batches of 100 and counts distinct job IDs within each region. A multi-country job can contribute to several regions. Best matches first prioritizes current qualified scores and keeps other openings in posting order. Country assignments use the stored location codes, which may include employer-country fallbacks. Pins represent countries, not office addresses.
- Offline geographic data in `frontend/src/features/discover/world.json` uses simplified equirectangular [Natural Earth boundaries via world-atlas 2.0.2](https://cdn.jsdelivr.net/npm/world-atlas@2.0.2/countries-110m.json) and approximate [Google DSPL country centers](https://github.com/google/dspl/blob/master/samples/google/canonical/countries.csv) with display adjustments. The client loads no third-party map tiles.
- **Discovery Views:** `All Active` (`GET /api/v1/jobs`), `Eligible for Me` (`GET /api/v1/jobs/eligible`), and `Qualified` (`GET /api/v1/matches?qualifiedOnly=true`).
- **Debounced Search:** 300ms debounced search with stale-response cancellation (`reqSeq`).
- **Expandable Filters:** Location, Work Mode (`REMOTE`/`HYBRID`/`ONSITE`), Employment Type (`FULL_TIME`/`INTERNSHIP`/`PART_TIME`/`CONTRACT`), Date Posted window (`24h`/`3d`/`7d`/`14d`/`30d`), and Fresher Friendly (`0–1 yr`).
- **Preloaded Enrichment (Zero N+1):** Saved job IDs and latest non-stale match summaries are fetched once on mount rather than per job card.
- **Compact Preview Panel:** Displays `MatchRing`, matched/missing required skills (`skills.matchedRequired`/`skills.missingRequired`), sanitized plain-text description (`white-space: pre-line`), Save/Unsave toggle with optimistic rollback on failure, and external **View official posting** link (never auto-submits or marks applied).
- **Providers:** Greenhouse, Ashby, and Lever only.
