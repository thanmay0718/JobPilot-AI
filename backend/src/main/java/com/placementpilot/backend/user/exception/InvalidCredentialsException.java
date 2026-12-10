package com.placementpilot.backend.user.exception;

/**
 * Thrown for invalid credentials or non-authenticatable accounts without leaking account existence.
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid email or password.");
    }
}
