package com.example.inventory.exception;

/**
 * Thrown when a request contains an invalid value that bean validation
 * cannot catch (unsupported sort field, unsupported file type, ...).
 * Mapped to HTTP 400 Bad Request.
 */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
