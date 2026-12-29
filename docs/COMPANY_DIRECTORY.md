# Company Directory & Profile — JobPilot AI

## Directory (`CompaniesPage.tsx`)
- Heading: **"Explore companies."**
- Summary cards: Verified Companies (All), With Active Openings, With Qualified Matches, Previously Applied.
- Search (debounced `280ms`), sorting (`relevant`, `best_match`, `openings`, `recent`, `name_asc`, `name_desc`), Grid/List view toggle, and expandable filters (industry, company size, alias-aware job location, work mode, employment type, fresher friendly, has active openings, qualified matches, previously applied).
- Changing any filter or search resets pagination to page `0`.

## Dedicated Company Profile
Signed-in users can open `/companies/{companyId}` using a company UUID. The browser's Back and Forward buttons navigate between the directory and profiles. A new session still requires sign-in. Details, insights, history and openings have independent retry controls. Matches and Skills share one insights response.

5 segmented tabs:
1. **Overview** — recommendation reasons, active locations, role tags.
2. **Open Positions** — active company jobs with synchronized `SavedJobsContext` Save/Unsave and **Analyze Resume** deep-link into `Resumes → Job Analysis`.
3. **Your Matches** — analyzed, qualified, below-threshold, and average match score (displays `Not analyzed` when unavailable, never `0%`).
4. **Skills & Requirements** — frequently required skills and missing required skill evidence from non-stale active matches.
5. **Application History** — personal submitted/active/interview/offer summary and snapshot table (ADR-026).
