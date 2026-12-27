# Dynamic Job Preferences — JobPilot AI

Updated in `Task 1.17.3.1` (`V23__add_email_verification_and_custom_roles.sql`).

## Searchable Job Roles
- Local extensible catalogue (`frontend/src/data/catalogs.ts`) with 33 roles, aliases (`sde`, `java`, `spring`, `ml`, `bi`, `sre`, etc.), search-as-you-type, multi-selection chips, priority ordering, and custom role creation (`+ Add "<custom>"`).
- Backend `preferred_roles` table now allows nullable `role_category` alongside `custom_role_label VARCHAR(120)` with CHECK constraint `chk_preferred_roles_identity` ensuring at least one identifier is present.
- Existing 5 canonical `RoleCategory` records remain 100% backward compatible.

## Searchable Work Locations
- Local extensible Indian & remote catalogue (`LOCATION_CATALOG`) supporting 27 cities/remote options with alias normalization (`Bangalore ↔ Bengaluru`, `Gurgaon ↔ Gurugram`, `Vizag ↔ Visakhapatnam`), custom city entry, and full preservation of `city`, `state`, `countryCode`, and `remoteRegion`.

## Minimum Match Score Control
- Replaced native number input with `MatchScoreSlider.tsx`: deterministic `−` / `+` buttons (±1%), accessible range slider (`0–100`, integer), synchronized direct numeric input, and zero mouse-wheel accidental increments.
- Backend `JobMatchingService.resolveUserMinMatchScore(...)` now prioritizes `JobPreference.minMatchScore` (including explicit `0%`) over default `NotificationPreference.minMatchScore`.
