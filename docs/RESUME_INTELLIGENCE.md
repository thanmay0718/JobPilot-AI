# Resume Intelligence — JobPilot AI

Unified overview of the Resume Intelligence workspace inside `/resumes` (`ResumesPage.tsx`), combining Tasks `1.17.8`–`1.17.9.2`.

## Capabilities
- **My Resumes & Version History (`V24`):** Independent `resume_collections`, monotonic version numbers never reused after deletion, rename without changing `file_name` or `storage_key`, explicit primary resume confirmation modal, authenticated inline PDF preview (`URL.revokeObjectURL` cleanup).
- **Resume Health & Internal ATS Readability (`resumeIntelligenceUtils.ts`):** Deterministic `v1.0-deterministic` 5-dimension health rubric (fresh-graduate safe) and observable parse-based ATS readability checks.
- **Job-Specific Resume Analyzer (`POST /api/v1/matches/jobs/{jobId}/analyze`):** Side-effect-free matching using an exact resume version without mutating primary resume, automatic matches, snapshots, or notifications.
- **Profile vs Resume Skill Evidence (`resumeEvidenceUtils.ts`):** Controlled alias normalization with strict token-boundary false-positive guards (`Java` vs `JavaScript`, `C` vs `C++`/`C#`, `SQL` vs `PostgreSQL`, `React` vs `React Native`, `Spring` vs `Spring Boot`, `Go` vs English verb `"go"`), displaying short actual excerpts from parsed sections and requiring explicit confirmation before adding any skill to the profile.
- **Bullet-Level Resume Coach:** Deterministic analysis of extracted project and experience statements flagging generic openings, overly long bullets, and missing outcome context without fabricating metrics or modifying uploaded files.
- **Version Comparison:** Side-by-side comparison of two owned resume versions against the same job, displaying percentage-point deltas only when both analyses are available and use the same algorithm version.
