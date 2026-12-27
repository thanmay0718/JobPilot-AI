# Application Status Lifecycle

Enforced centrally by `ApplicationLifecyclePolicy.java` and persisted in `applications` + immutable `application_events`.

## Lifecycle Diagram

```mermaid
stateDiagram-v2
    [*] --> PENDING_APPROVAL
    PENDING_APPROVAL --> APPROVED
    PENDING_APPROVAL --> SKIPPED
    PENDING_APPROVAL --> SUBMITTED
    PENDING_APPROVAL --> WITHDRAWN
    APPROVED --> SUBMITTED
    APPROVED --> SKIPPED
    APPROVED --> WITHDRAWN
    SKIPPED --> PENDING_APPROVAL
    SKIPPED --> APPROVED
    SKIPPED --> SUBMITTED
    SUBMITTED --> UNDER_REVIEW
    SUBMITTED --> SHORTLISTED
    SUBMITTED --> ASSESSMENT
    SUBMITTED --> INTERVIEW
    SUBMITTED --> OFFER
    SUBMITTED --> REJECTED
    SUBMITTED --> WITHDRAWN
    UNDER_REVIEW --> SHORTLISTED
    UNDER_REVIEW --> ASSESSMENT
    UNDER_REVIEW --> INTERVIEW
    UNDER_REVIEW --> OFFER
    UNDER_REVIEW --> REJECTED
    UNDER_REVIEW --> WITHDRAWN
    SHORTLISTED --> ASSESSMENT
    SHORTLISTED --> INTERVIEW
    SHORTLISTED --> OFFER
    SHORTLISTED --> REJECTED
    SHORTLISTED --> WITHDRAWN
    ASSESSMENT --> SHORTLISTED
    ASSESSMENT --> INTERVIEW
    ASSESSMENT --> OFFER
    ASSESSMENT --> REJECTED
    ASSESSMENT --> WITHDRAWN
    INTERVIEW --> ASSESSMENT
    INTERVIEW --> OFFER
    INTERVIEW --> REJECTED
    INTERVIEW --> WITHDRAWN
    OFFER --> OFFER_ACCEPTED
    OFFER --> OFFER_DECLINED
    OFFER --> REJECTED
    OFFER --> WITHDRAWN
    OFFER_ACCEPTED --> WITHDRAWN
    OFFER_DECLINED --> [*]
    REJECTED --> [*]
    WITHDRAWN --> [*]
```

## Transition Rules

- **Idempotency:** Transitioning from status `S` to `S` is permitted as a no-op.
- **Realistic skipped stages:** Candidates may progress directly from `SUBMITTED` to `SHORTLISTED`, `ASSESSMENT`, `INTERVIEW`, or `OFFER`.
- **Terminal states:** `OFFER_DECLINED`, `REJECTED`, and `WITHDRAWN` do not allow normal outward transitions.
- **Explicit corrections:** Passing `correction: true` allows overriding the standard transition matrix **only** when a non-blank `comment` is supplied for the immutable `application_events` audit record.
- **Offer auto-transition:** Upserting an offer with `decision: ACCEPTED` or `DECLINED` on an `OFFER` application automatically transitions the parent application to `OFFER_ACCEPTED` or `OFFER_DECLINED`.
