# Matching Quality Benchmark — JobPilot AI

Implemented in [MatchingQualityBenchmarkTest.java](../backend/src/test/java/com/placementpilot/backend/matching/MatchingQualityBenchmarkTest.java) using isolated synthetic fixtures (zero live DB writes).

Covers:
- **38 parameterized real-world role titles** across engineering (17), technical customer-facing (5), engineering management (1), non-engineering (14), and unknown (1).
- **8 fresher eligibility scenarios** (fresh graduate, mandatory 3+ years, preferred-only 2 years, wrong graduation batch, Sales VP, Engineering Manager, Senior SWE, remote wrong country).
- **5 qualification guard scenarios** (Account Executive at 100% score, Engineering Manager, expired job, stale match, valid `0%` score with explicit `0` threshold).
- **Boilerplate & alias skill extraction checks** (Glean integration boilerplate containing `GitHub` + `"rest"` returns empty; real backend description extracts `java`, `spring boot`, `postgresql`, `rest`, `kubernetes`, `aws`, `typescript`, `react` with zero false positives).
