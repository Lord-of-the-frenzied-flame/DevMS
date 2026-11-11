package com.example.inventory.exception;

/**
 * Thrown when a request is well-formed but breaks a business rule
 * (insufficient stock, duplicate email, illegal status change, ...).
 * Mapped to HTTP 409 Conflict.
 */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }
}
