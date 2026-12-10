package com.placementpilot.backend.common.exception;

/**
 * Thrown when creating a duplicate resource (e.g., duplicate skill association).
 */
public class ResourceConflictException extends RuntimeException {

    public ResourceConflictException(String message) {
        super(message);
    }
}
