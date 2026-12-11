package com.placementpilot.backend.job.collection.http;

import java.io.IOException;

/**
 * Thrown when a provider response exceeds the maximum allowed size.
 */
public class ResponseTooLargeException extends IOException {

    public ResponseTooLargeException(String message) {
        super(message);
    }
}
