# Frontend Onboarding — JobPilot AI

## Flow & Routes
- `/` — Cinematic black Welcome screen with pointer-responsive 3D orbital `JobPilotMark`
- `/login` — Sign in (`POST /api/v1/auth/login`)
- `/register` — Account creation (`POST /api/v1/auth/register`, client-side confirm password validation)
- `/onboarding/welcome` — Personalized welcome using authenticated user's first name
- `/onboarding/personal` — `GET`/`PUT /api/v1/profile`
- `/onboarding/education` — `GET`/`POST`/`PUT`/`DELETE /api/v1/profile/education`
- `/onboarding/skills` — `GET`/`POST`/`DELETE /api/v1/profile/skills` (suggestions never auto-assigned)
- `/onboarding/preferences` — `GET`/`PUT /api/v1/profile/preferences`
- `/onboarding/resume` — `GET`/`POST /api/v1/profile/resume`, `POST /{id}/parse`, `GET /{id}/parsed` (honestly distinguishes `.doc` storage vs PDF/DOCX parsing; preserves uploaded resume on parse failure for retry)
- `/onboarding/review` — Fresh server-verified summary with Edit links and `PUT /api/v1/onboarding/complete`
- `/onboarding/complete` — Animated checkmark orb + CTA to `/overview`
- `/overview` — Minimal protected workspace landing using **real** authenticated user and onboarding status (zero synthetic data in production builds)

## Design Preview Isolation
The Task 1.17.1 synthetic design preview is gated behind `import.meta.env.DEV && pathname === '/__design-preview'` so production builds never expose synthetic candidate data.
