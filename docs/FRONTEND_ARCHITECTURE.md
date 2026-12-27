# Frontend Architecture — JobPilot AI

## Stack (Task 1.17.1)
- **Framework:** React 19 + TypeScript 5.7 (strict mode incl. `noUncheckedIndexedAccess`)
- **Bundler:** Vite 6
- **Styling & Motion:** Native CSS custom properties, CSS transitions/keyframes, Web Animations-friendly `transform`/`opacity` motion, zero external UI/animation/icon/3D libraries.
- **API Boundary:** Single configurable base URL (`VITE_API_BASE_URL`, default `http://localhost:8080`) pointing exclusively to the Spring Boot backend. Vite dev server proxies `/api` to `http://localhost:8080`. The frontend **never** accesses PostgreSQL or Python FastAPI directly.

## Directory Structure (`frontend/src/`)
- `styles/` — `tokens.css` (semantic theme tokens), `motion.css` (keyframes & reduced-motion), `global.css`, `components.css`, `shell.css`
- `types/` — `navigation.ts` (typed workspace routes & metadata)
- `api/` — `client.ts` (`API_BASE_URL`, `ApiErrorPayload`, `PageResponse<T>`)
- `components/ui/` — `Icons.tsx` (original JobPilot geometric mark + 1.6px-stroke SVG icons), `Button.tsx`, `TiltCard.tsx`, `MatchRing.tsx`, `Overlays.tsx` (`Modal`, `Dropdown`, `ToastRegion`), `Primitives.tsx` (`Badge`, `StatCard`, `ProgressBar`, `SegmentedControl`, `ToggleSwitch`, `Avatar`, `Skeleton`, `EmptyState`, `ErrorState`, `UploadZone`, `Pagination`)
- `layouts/` — `AppShell.tsx` (collapsible desktop sidebar, sticky frosted-glass topbar, mobile drawer, floating bottom nav)
- `features/preview/` — `DesignSystemPreview.tsx` (development-only synthetic preview)
- `App.tsx`, `main.tsx`

## Commands
```bash
cd frontend
npm install
npm run dev        # http://localhost:5173
npm run typecheck  # tsc --noEmit
npm run build      # tsc --noEmit && vite build
```
