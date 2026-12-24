package com.placementpilot.backend.job.collection;

/**
 * Stable error-category identifiers used across collection runs, source health records,
 * and raw-record processing errors. Mirrors the string-category convention of the
 * careers URL verification layer.
 */
public final class CollectionErrorCategories {

    public static final String CONFIGURATION_MISSING = "CONFIGURATION_MISSING";
    public static final String CONFIGURATION_INVALID = "CONFIGURATION_INVALID";
    public static final String NO_ADAPTER = "NO_ADAPTER";
    public static final String RATE_LIMITED = "RATE_LIMITED";
    public static final String TIMEOUT = "TIMEOUT";
    public static final String NETWORK_ERROR = "NETWORK_ERROR";
    public static final String DNS_FAILURE = "DNS_FAILURE";
    public static final String TLS_ERROR = "TLS_ERROR";
    public static final String RESPONSE_TOO_LARGE = "RESPONSE_TOO_LARGE";
    public static final String MALFORMED_RESPONSE = "MALFORMED_RESPONSE";
    public static final String INTERRUPTED = "INTERRUPTED";
    public static final String ENQUEUE_FAILED = "ENQUEUE_FAILED";
    public static final String UNEXPECTED_ERROR = "UNEXPECTED_ERROR";
    public static final String NORMALIZATION_FAILED = "NORMALIZATION_FAILED";
    public static final String PERSISTENCE_CONFLICT = "PERSISTENCE_CONFLICT";
    public static final String UNKNOWN = "UNKNOWN";

    private CollectionErrorCategories() {
    }

    public static String forHttpStatus(int statusCode) {
        return "HTTP_" + statusCode;
    }
}
