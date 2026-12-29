# Notification Center — JobPilot AI

Implemented in **Task 1.17.11** inside the authenticated `AppShell` under the **Notifications** route (`/notifications`).

## Architecture
- **Frontend:**
  - `NotificationContext.tsx` — shared unread count, recent items, `generationRef` stale-session guard, logout/user-switch reset, visibility-aware focus refresh, optimistic mark-read with rollback.
  - `NotificationBellDropdown.tsx` — top-bar bell with unread badge, up to 5 recent items, mark-read, mark-all-read, preferences shortcut, Escape-to-close, and outside-click dismissal.
  - `NotificationsPage.tsx` — black-first workspace featuring Today's Career Briefing, Top Opportunity Spotlight (`MatchRing`), category tabs (`All Updates`, `Best Matches`, `Career`, `Security`), read-state filters (`All`, `Unread`, `Read`), search, smart time grouping (`Today`, `Yesterday`, `Earlier This Week`, `Older Updates`), expandable detail modal, and Preferences view.
  - `notificationUtils.ts` — pure utility helpers tested via Node `--experimental-strip-types --test`.
- **Backend:**
  - `NotificationController.java` + `NotificationService.java` — extended `GET /api/v1/notifications` with `category` and `q` filters and added `GET /api/v1/notifications/summary`.
  - `NotificationEligibilityService.java` — single source of truth enforcing verified active company, valid HTTP/HTTPS official URL, parsed resume, latest non-stale `QUALIFIED` match, non-engineering/management role guard, already-applied suppression, and explicit `0` threshold handling.
  - `NotificationPriorityPolicy.java` — deterministic `EXCEPTIONAL` (90–100%), `STRONG` (80–89.99%), `GOOD` (75–79.99%), and `BELOW_ALERT_THRESHOLD` bands.
  - `EmailTemplateRenderer.java` — added `renderDigest(...)` producing dark-mode friendly, inline-CSS Gmail HTML + plain-text alternative + RFC 2822 MIME (`multipart/alternative`), max 5 opportunities, empty-digest suppression, zero tracking pixels, and strict HTML escaping.
