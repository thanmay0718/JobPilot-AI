package com.placementpilot.backend.company.entity;

/**
 * Operational health state of a company source or job source.
 */
public enum SourceHealthStatus {
    HEALTHY,
    DEGRADED,
    FAILING,
    DISABLED,
    UNKNOWN
}
