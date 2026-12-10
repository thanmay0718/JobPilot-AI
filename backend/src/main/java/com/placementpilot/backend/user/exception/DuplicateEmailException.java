package com.placementpilot.backend.user.exception;

/**
 * Thrown when attempting to register with an email that already exists.
 */
public class DuplicateEmailException extends RuntimeException {

    public DuplicateEmailException() {
        super("Unable to complete registration with the provided email.");
    }
}
