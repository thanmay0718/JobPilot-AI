# Job Normalization Rules — PlacementPilot AI

All normalization is deterministic and implemented in `com.placementpilot.backend.job.collection.normalization`.

## 1. Title & Role Category
- **Title (`JobNormalizationService`)**: Trims leading/trailing whitespace and collapses repeated internal whitespace while preserving seniority and meaningful wording. `normalizedTitle` is lowercased for matching.
- **Role Category (`RoleCategoryClassifier`)**: Deterministically maps titles to the 5 approved `RoleCategory` values (`SDE_SOFTWARE_ENGINEER`, `JAVA_BACKEND_DEVELOPER`, `FULL_STACK_DEVELOPER`, `SOFTWARE_ENGINEERING_INTERN`, `GRADUATE_ENGINEER_TRAINEE`).

## 2. Locations (`JobLocationParser`)
- Preserves the original provider string in `job_locations.raw_location_text`.
- Supports multiple locations per job (`secondaryLocations`, `offices`).
- Detects `remote` when `"remote"` appears in the location text.
- Detects explicit country names/codes; only falls back to the company's `country_code` when no country is specified in the text (never assumes India-based solely because a company operates in India).

## 3. Employment Type & Work Mode
- **Employment Type (`JobEmploymentType`)**: Maps provider hints/title signals to `FULL_TIME`, `PART_TIME`, `INTERNSHIP`, `CONTRACT`, `TEMPORARY`, `GET_PROGRAM`, or `UNKNOWN` (never fabricates `FULL_TIME` when no signal exists).
- **Work Mode (`WorkMode`)**: Maps provider hints/location signals to `ONSITE`, `HYBRID`, `REMOTE`, or `UNSPECIFIED`.

## 4. Description Sanitization (`DescriptionSanitizer`)
- Strips `<script>`, `<iframe>`, `<style>`, inline event handlers (`on*`), and `javascript:` URIs before persistence while preserving readable text/safe structure.

## 5. Timestamps
- Publication dates (`publishedAt`) are normalized to UTC (`Instant`).
- When unavailable, `publishedAt` remains `null` and is never invented from `first_seen_at`.
