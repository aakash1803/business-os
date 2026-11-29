package com.businessos.common;

/**
 * Thrown when a requested domain resource does not exist or is not active.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
