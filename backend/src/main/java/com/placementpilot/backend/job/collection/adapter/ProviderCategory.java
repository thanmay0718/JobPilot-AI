package com.placementpilot.backend.job.collection.adapter;

/**
 * Classifies job discovery providers so company-specific ATS boards, multi-company
 * aggregators, and official company career portals can coexist under one contract.
 */
public enum ProviderCategory {
    /** Category A: company-specific ATS boards (Greenhouse, Lever, Ashby, etc.). */
    COMPANY_ATS(2),
    /** Category B: authorized multi-company job aggregator APIs (e.g., FreeHire). */
    AGGREGATOR(3),
    /** Category C: verified official company career portals (highest authority). */
    COMPANY_CAREER_PORTAL(1),
    /** Other approved discovery sources (lowest default priority). */
    OTHER(4);

    private final int defaultPriority;

    ProviderCategory(int defaultPriority) {
        this.defaultPriority = defaultPriority;
    }

    /** Lower numeric value indicates higher source authority. */
    public int defaultPriority() {
        return defaultPriority;
    }
}
