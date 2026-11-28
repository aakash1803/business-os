package com.businessos.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Externalized authentication, CORS, and Cognito redirect properties.
 */
@Validated
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(
        @NotBlank String frontendOrigin,
        @NotBlank String frontendUrl,
        @NotBlank String cognitoDomain,
        @NotBlank String logoutRedirectUri,
        boolean cookieSecure) {}
