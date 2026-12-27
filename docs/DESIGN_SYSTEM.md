# Design System — JobPilot AI

## Colour System (Black-First)
| Token | Value | Usage |
|---|---|---|
| `--bg-primary` | `#000000` | Primary canvas |
| `--bg-secondary` | `#0A0A0A` | Subtle secondary wells |
| `--bg-sidebar` | `#070707` | Desktop sidebar / mobile drawer |
| `--surface-card` | `#141414` | Primary cards, inputs, tables |
| `--surface-elevated` | `#1C1C1E` | Active nav, secondary buttons, spotlight cards |
| `--surface-hover` | `#242426` | Interactive hover surfaces |
| `--text-primary` | `#F5F5F7` | Primary headings & data |
| `--text-secondary` | `#A1A1AA` | Supporting body & labels |
| `--text-muted` | `#8E8E93` | Hints, timestamps, metadata |
| `--accent-primary` | `#0A84FF` | Primary accent, active indicator, focus ring |
| `--accent-positive` | `#30D158` | High match (`≥ 80%`), positive status |
| `--accent-warning` | `#FF9F0A` | Caution, missing skill, review status |
| `--accent-negative` | `#FF453A` | Destructive actions, errors |
| `--border-subtle` | `rgba(255,255,255,0.08)` | Hairline borders |
| `--border-elevated` | `rgba(255,255,255,0.14)` | Focused/elevated borders |

## Typography
- **Font Stack:** `-apple-system, BlinkMacSystemFont, "Segoe UI", Inter, system-ui, sans-serif` (zero proprietary bundled fonts).
- **Scale:** Hero `2.5–3.5rem`, Page `1.75–2.25rem`, Section `1.3–1.55rem`, Card `1.0625rem`, Body `0.9375rem`, Support `0.8125rem`, Label `0.75rem`, Stat `1.85–2.5rem`.
- **Numbers:** `font-variant-numeric: tabular-nums` on all KPI values, percentages, table scores, and pagination.

## Spacing & Radii
- **8px scale:** `4, 8, 12, 16, 20, 24, 32, 40, 48, 64, 80, 96px`.
- **Layout:** Expanded sidebar `248px`, collapsed `76px`, topbar `68px`, mobile floating bottom nav `68px` + `env(safe-area-inset-bottom)`.
- **Radii:** `8px` (sm), `12px` (md), `16px` (lg), `22px` (xl), `9999px` (pill).

## Brand Identity
- Original geometric **JobPilot AI** forward-navigation wing rendered inside a dark layered squircle tile (`JobPilotMark` in `Icons.tsx`).
