package com.placementpilot.backend.job.collection.normalization;

/**
 * Thrown when a raw payload cannot be normalized into a canonical job (e.g., missing
 * title or posting URL). The observation is not persisted; the run records the failure.
 */
public class NormalizationException extends RuntimeException {

    public NormalizationException(String message) {
        super(message);
    }
}
