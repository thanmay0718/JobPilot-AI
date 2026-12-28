# Recruiter Management — JobPilot AI

Integrated inside the **Recruiters** tab of `InterviewsPage.tsx`.

- **Backend Endpoints:** `GET /api/v1/applications/recruiters` (new list-all owned contacts) and `PUT /api/v1/applications/{id}/recruiter` (existing upsert).
- Supports search by name/company/designation, international phone formats, safe external profile URLs (`http`/`https` only), and zero automatic email/phone/LinkedIn outreach.
