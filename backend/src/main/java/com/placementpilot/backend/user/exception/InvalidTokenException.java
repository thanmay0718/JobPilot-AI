package com.placementpilot.backend.user.exception;

/**
 * Thrown when a refresh token is missing, malformed, expired, revoked, or reused.
 */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String message) {
        super(message);
    }
}
