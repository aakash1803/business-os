package com.businessos.auth;

/**
 * Authenticated user claims returned to the SPA without exposing OAuth tokens.
 */
public record AuthUserResponse(
        String sub,
        String email,
        String name,
        String username,
        Boolean emailVerified) {}
