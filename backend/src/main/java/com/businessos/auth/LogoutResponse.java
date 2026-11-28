package com.businessos.auth;

/**
 * Cognito Hosted UI logout URL returned after server-side session invalidation.
 */
public record LogoutResponse(String logoutUrl) {}
