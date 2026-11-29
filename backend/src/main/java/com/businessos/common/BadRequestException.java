package com.businessos.common;

/**
 * Thrown when client-supplied request data violates domain validation rules.
 */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
