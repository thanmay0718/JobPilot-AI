# Motion Guidelines — JobPilot AI

## Timing & Easing Tokens
- Primary spring curve: `--ease-spring: cubic-bezier(0.22, 1, 0.36, 1)`
- Out curve: `--ease-out: cubic-bezier(0.16, 1, 0.3, 1)`
- Durations:
  - Button press (`scale(0.97)`): `120ms`
  - Hover / focus feedback: `180ms`
  - Dropdown expansion: `220ms`
  - Sidebar collapse/expand: `300ms`
  - Modal & toast entrance: `320ms`
  - Page section reveal: `360ms` (staggered `40/90/140/190ms`)

## Performance & Accessibility Rules
1. Animate **only** `transform`, `opacity`, and SVG `stroke-dashoffset`.
2. **Selective 3D depth:** `TiltCard` caps pointer rotation at `2–3.5°` and automatically disables on touch devices (`pointerType === 'touch'` and `@media (hover: none)`). Never tilt forms, tables, or long text.
3. **Reduced motion:** `@media (prefers-reduced-motion: reduce)` collapses all durations/delays and disables reveal transforms.
4. No continuous full-screen or decorative background animation loops.
