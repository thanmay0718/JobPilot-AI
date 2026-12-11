package com.placementpilot.backend.job.collection.adapter;

import com.placementpilot.backend.job.collection.ingestion.RawJobPayload;

import java.util.List;

/**
 * Outcome of one adapter collection execution. Errors are reported as structured results,
 * never thrown across the orchestration boundary.
 */
public record AdapterResult(
        boolean success,
        List<RawJobPayload> payloads,
        Integer httpStatus,
        long durationMs,
        String errorCategory,
        String errorMessage) {

    public static AdapterResult success(List<RawJobPayload> payloads, Integer httpStatus, long durationMs) {
        return new AdapterResult(true, List.copyOf(payloads), httpStatus, durationMs, null, null);
    }

    public static AdapterResult failure(String errorCategory, Integer httpStatus, long durationMs, String errorMessage) {
        return new AdapterResult(false, List.of(), httpStatus, durationMs, errorCategory, truncate(errorMessage));
    }

    private static String truncate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= 500 ? message : message.substring(0, 500);
    }
}
