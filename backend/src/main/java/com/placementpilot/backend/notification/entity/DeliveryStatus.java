package com.placementpilot.backend.notification.entity;

/**
 * Delivery and retry state machine for notification channel dispatches.
 */
public enum DeliveryStatus {
    PENDING,
    DEFERRED,
    PROCESSING,
    SENT,
    FAILED,
    RETRY_SCHEDULED,
    UNKNOWN_OUTCOME,
    DEAD_LETTER,
    CANCELLED
}
