# Assessment Tracking — JobPilot AI

Integrated inside the **Assessments** tab of `InterviewsPage.tsx` reusing `ApplicationInterviewRound` (`ONLINE_ASSESSMENT`, `CODING_TEST`) — zero duplicate schema.

- Displays title, company, role, due timestamp in configured timezone, and derived `Overdue` badge when past due while still `SCHEDULED`/`RESCHEDULED`.
- Opening an assessment URL never marks the assessment completed; completion and result require explicit candidate confirmation.
