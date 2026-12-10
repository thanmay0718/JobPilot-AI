package com.placementpilot.backend.notification.entity;

/**
 * Delivery and retry state machine for notification channel dispatches.
 */
public enum DeliveryStatus {
    PENDING,
    SENT,
    FAILED,
    RETRY_SCHEDULED,
    DEAD_LETTER
}
