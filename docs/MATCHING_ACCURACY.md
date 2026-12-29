# Matching Accuracy Audit — JobPilot AI

## Why Multiple Roles Scored `89.21%`
Mathematically verified against `ai-service/app/services/matching_engine.py`:
- Known weights: `SKILLS (55) + ROLE (20) + LOCATION_WORK_MODE (10) = 85` (`EXPERIENCE = 15` unknown, excluded from denominator).
- **Commure — Software Engineer (India):** `5/6` required skills (`83.33%`) + `100%` role + `100%` location/work mode → `(55 × 83.33 + 20 × 100 + 10 × 100) / 85 = 89.21%`.
- **Glean — Strategic Solutions Engineer:** `5/6` required skills (`AWS, Azure, Github, Java, Python` vs `GCP`) + `100%` legacy role fallback + `100%` location/work mode → `89.21%`.

The arithmetic was exact; the **input defects** were:
1. Glean's product integration boilerplate mentioning `GitHub` (removed from `JobSkillExtractorService`).
2. Legacy `RoleCategoryClassifier` mapping `Solutions Engineer` and non-engineering roles to `SDE_SOFTWARE_ENGINEER` (guarded by `RoleClassificationService` in `MatchQualityEvaluator`).

## Formula Separation
- Weights preserved unchanged: `SKILLS 55%` (80% required / 20% preferred), `ROLE 20%`, `EXPERIENCE 15%`, `LOCATION_WORK_MODE 10%`.
- Explicit `minMatchScore = 0` respected (`>= 0`).
- Valid `0%` scores preserved and distinguished from `UNKNOWN`.
