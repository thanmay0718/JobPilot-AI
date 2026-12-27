# JobPilot AI — Automated End-to-End Workflow (Task 1.15)

This document describes the complete, verified JobPilot AI automation pipeline from job discovery through Gmail notification delivery (with safe defaults: all schedulers disabled and Gmail in dry-run mode until explicitly enabled).

```mermaid
flowchart LR
    subgraph Discovery["1. Job Discovery (Greenhouse / Lever / Ashby)"]
        DS["JobDiscoveryScheduler\n(DISCOVERY_SCHEDULER_ENABLED=false)"] --> CO["JobCollectionOrchestrator\n+ ProviderRateLimiter"]
        CO --> NORM["JobNormalizationService"]
        NORM --> DEDUP["JobDeduplicationService\n+ SourceAuthorityPolicy"]
        DEDUP --> JOBS[("PostgreSQL\njobs & job_source_records")]
    end

    subgraph Matching["2. Automatic Matching"]
        MS["AutoMatchingScheduler\n(AUTO_MATCHING_ENABLED=false)"] --> EL["JobQueryService\n.findEligibleJobIds()"]
        EL --> FP["MatchInputFingerprintService\n(SHA-256)"]
        FP -->|Changed/New| AI["FastAPI AI Service\nPOST /internal/v1/match/score"]
        AI --> QE["MatchQualityEvaluator"]
        QE --> JM[("PostgreSQL\njob_matches & match_explanations")]
    end

    subgraph Notify["3. Notification Orchestration"]
        NS["NotificationOrchestrationScheduler\n(NOTIFICATIONS_ORCHESTRATION_ENABLED=false)"] --> NEL["NotificationEligibilityService\n(userId, jobId idempotency)"]
        NEL --> QH["QuietHoursEvaluator\n(Asia/Kolkata [start, end))"]
        QH --> NDB[("PostgreSQL\nnotifications & notification_delivery_logs")]
    end

    subgraph Email["4. Gmail Delivery Worker"]
        GS["EmailDeliveryScheduler\n(GMAIL_ENABLED=false, GMAIL_DRY_RUN=true)"] --> CL["tryClaimDelivery()\n(atomic DB lease)"]
        CL --> TPL["EmailTemplateRenderer\n(HTML + plain-text, max 5 skills)"]
        TPL -->|DRY_RUN| DRY["Log prepared\n(0 Gmail calls, 0 attempts)"]
        TPL -->|LIVE| GM["GmailApiClient\n(users.messages.send)"]
    end

    JOBS --> EL
    JM --> NEL
    NDB --> CL
```

## Key Safety Defaults
- `DISCOVERY_SCHEDULER_ENABLED=false`
- `AUTO_MATCHING_ENABLED=false`
- `NOTIFICATIONS_ORCHESTRATION_ENABLED=false`
- `GMAIL_ENABLED=false`
- `GMAIL_DRY_RUN=true`
- **No autonomous job applications** (explicit user approval is always required).
- **No WhatsApp/Telegram delivery** in this phase.
