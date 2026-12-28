# Offer Management & Comparison — JobPilot AI

Integrated inside the **Offers** tab of `InterviewsPage.tsx`.

- **Backend Endpoints:** `GET /api/v1/applications/offers` (new list-all owned offers) and `PUT /api/v1/applications/{id}/offer` (existing upsert with auto-transition for `ACCEPTED`/`DECLINED` when application is in `OFFER`).
- **Formatting:** Indian locale formatting (`en-IN`) for `INR` (`₹6,00,000 / year`, `₹15,000 / month`); locale-aware formatting for other currencies. Unknown monetary values display `Not specified`, never `0`.
- **Comparison:** Side-by-side table for 2–3 selected offers with explicit warning when currencies differ (no undocumented conversion; never auto-declares a winner).
