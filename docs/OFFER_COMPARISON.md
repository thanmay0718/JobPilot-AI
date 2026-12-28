# Offer Comparison — JobPilot AI

Side-by-side comparison inside the **Offers** tab of `InterviewsPage.tsx` for 2–3 selected employment or internship offers.

## Accuracy Rules
- Distinguishes annual full-time salary (`/ year`) from monthly internship stipend (`/ month`).
- Separates fixed and variable compensation without double-counting.
- Uses `en-IN` grouping for `INR` (`₹6,00,000 / year`, `₹15,000 / month`) and locale-aware formatting for other currencies.
- Missing values render as `Not specified`, never `0`.
- Warns explicitly when selected offers use different currencies; never performs undocumented FX conversion and never auto-declares a winner.
- Recording `ACCEPTED` or `DECLINED` requires explicit confirmation inside a modal stating *"No message will be sent to the employer."*
