package com.placementpilot.backend.company.entity;

/**
 * Outcome of the most recent crawl attempt for a company hiring source.
 */
public enum CrawlStatus {
    SUCCESS,
    FAILED,
    RATE_LIMITED,
    NOT_RUN
}
