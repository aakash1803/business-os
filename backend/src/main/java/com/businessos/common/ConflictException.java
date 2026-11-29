package com.businessos.common;

/**
 * Thrown when an operation violates a domain uniqueness or state conflict constraint.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }

    public ConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
