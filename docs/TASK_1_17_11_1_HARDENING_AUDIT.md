# Task 1.17.11.1 — Notification Intelligence, Digest Automation & Scalability Audit

## Confirmed Gaps Fixed (Zero Migrations Modified)
1. **Production Gmail Digest Delivery (`GmailDigestDeliveryService.java`):**
   - Verified `EmailTemplateRenderer.renderDigest(...)` was previously unused by production code.
   - Implemented `GmailDigestDeliveryService` wiring `renderDigest(...)` to the existing Gmail OAuth infrastructure with:
     - Database-backed daily frequency caps (`maxImmediatePerDay=2`, `maxDigestsPerDay=1`, `maxOpeningsPerDigest=5`, `immediateMinMatchScore=90`, `digestHourLocal=9` in `GmailProperties.java`).
     - Candidate-local timezone day boundaries and quiet-hours enforcement (`QuietHoursEvaluator`).
     - Duplicate job suppression within the same digest.
     - Empty-digest suppression.
     - External Gmail HTTP dispatch strictly **outside** database transactions.
     - Safe ambiguous outcome handling (`UNKNOWN_OUTCOME`, never blindly retried).
2. **Removed 100-Row Summary Cap (`NotificationService.java`, `NotificationRepository.java`):**
   - Replaced `findTop100ByUserIdAndInAppVisibleTrueOrderByCreatedAtDescIdDesc` with bounded **keyset-paginated** batch scanning (`findVisibleByTypeBefore`, batch size `200`).
   - Verified exact totals across **`125` notifications** (`50` exceptional, `45` strong, `30` good, exact spotlight) in `GmailDigestDeliveryIntegrationTest`.
3. **Rule-Versioned Matching Fingerprints (`MatchInputFingerprintService.java`):**
   - Bumped `v=2|rules=r2-role-elig-skills` so legacy pre-1.17.10.4.2 evaluations do not suppress re-evaluation once matching runs.
4. **Level-3 Smart Grouping (`notificationUtils.ts`):**
   - Added `clusterNotificationsInBucket(...)` collapsing multiple job alerts from the same company inside a time bucket into compact clusters (e.g., `"2 opportunities at Glean"`) while isolating security/system alerts and preserving individual read states.

## Safety Verification
- **Real Gmail messages sent:** `0`
- **WhatsApp messages sent:** `0`
- **Existing Flyway migrations (`V1`–`V24`), `.env`, credentials, allowlists:** untouched.
- **New dependencies / commits / pushes:** `0`.
