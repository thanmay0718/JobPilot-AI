# Frontend Web Application (`frontend/`)

Black-themed React + TypeScript + Vite foundation for **JobPilot AI** (`Task 1.17.1`).

## Quick Start
```bash
npm install
npm run dev        # http://localhost:5173
npm run typecheck  # tsc --noEmit
npm run build      # tsc --noEmit && vite build
```

## Configuration
In local development, leave `VITE_API_BASE_URL` unset so the Vite dev server proxies same-origin `/api` requests to `http://localhost:8080`. For production deployments, set `VITE_API_BASE_URL` to the Spring Boot API origin.
Never place credentials or server-side secrets in frontend environment variables. All API traffic routes exclusively through the Spring Boot backend.

## Development-Only Design Preview
In dev mode (`npm run dev`), the Task 1.17.1 synthetic design-system preview is available at `/__design-preview` and excluded from production builds.

## Documentation
- [Frontend Architecture](../docs/FRONTEND_ARCHITECTURE.md)
- [Frontend Authentication](../docs/FRONTEND_AUTHENTICATION.md)
- [Frontend Onboarding](../docs/FRONTEND_ONBOARDING.md)
- [Design System](../docs/DESIGN_SYSTEM.md)
- [Motion Guidelines](../docs/MOTION_GUIDELINES.md)
- [Frontend API Contract](../docs/FRONTEND_API_CONTRACT.md)
