package com.businessos.customer;

import com.businessos.common.BadRequestException;
import com.businessos.tenant.ValidCountryCode;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Shared input normalization and validation helpers for customer domain services.
 */
final class CustomerValidation {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+$");
    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9A-Fa-f]{6}$");
    private static final ValidCountryCode.Validator COUNTRY_CODE_VALIDATOR =
            new ValidCountryCode.Validator();

    private CustomerValidation() {}

    static String requireNonBlank(String value, String fieldLabel, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException(fieldLabel + " is required");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BadRequestException(
                    fieldLabel + " must not exceed " + maxLength + " characters");
        }
        return trimmed;
    }

    static String normalizeOptional(String value, String fieldLabel, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw new BadRequestException(
                    fieldLabel + " must not exceed " + maxLength + " characters");
        }
        return trimmed;
    }

    static String normalizeEmail(String value) {
        String normalized = normalizeOptional(value, "Email", 320);
        if (normalized == null) {
            return null;
        }
        if (!EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new BadRequestException("Email must be a valid email address");
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    static String normalizeCountryCode(String value) {
        String normalized = normalizeOptional(value, "Country code", 2);
        if (normalized == null) {
            return null;
        }
        if (!COUNTRY_CODE_VALIDATOR.isValid(normalized, null)) {
            throw new BadRequestException(
                    "Country code must be a valid ISO 3166-1 alpha-2 code");
        }
        return normalized.toUpperCase(Locale.ROOT);
    }

    static String normalizeHexColor(String value) {
        String normalized = normalizeOptional(value, "Color", 7);
        if (normalized == null) {
            return null;
        }
        if (!HEX_COLOR_PATTERN.matcher(normalized).matches()) {
            throw new BadRequestException("Color must be a valid hex code (e.g., #RRGGBB)");
        }
        return normalized.toUpperCase(Locale.ROOT);
    }
}
