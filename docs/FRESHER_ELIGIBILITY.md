# Fresher Eligibility Intelligence — JobPilot AI

Implemented in [CandidateEligibilityEvaluator.java](../backend/src/main/java/com/placementpilot/backend/matching/service/CandidateEligibilityEvaluator.java).

## States
- `ELIGIBLE` — Explicit fresher/new-grad/entry-level/internship/`0 years` evidence with no mandatory blockers.
- `POTENTIALLY_ELIGIBLE` — No mandatory blocker detected; experience is unspecified or optional/preferred only.
- `INELIGIBLE` — Mandatory blocker (non-engineering role for engineering preferences, engineering leadership/senior title for fresher, mandatory `>= 1–2+ years` experience, graduation year mismatch, or explicit location/work-mode mismatch).
- `INSUFFICIENT_DATA` — Missing required candidate evidence (e.g., graduation year when job enforces one).

## Rules
- Optional/preferred experience never auto-rejects a fresher.
- Senior/staff/principal/VP/director/management titles never qualify as entry-level fresher roles.
- Mandatory eligibility failures always block `QUALIFIED` status in `MatchQualityEvaluator`, even at `100%` skill overlap.
