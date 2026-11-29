package com.businessos.tenant;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating optional tenant business profile fields.
 */
public record UpdateTenantProfileRequest(
        @Size(max = 1000, message = "Description must not exceed 1000 characters")
        String description,
        @Size(max = 32, message = "Phone must not exceed 32 characters")
        String phone,
        @Email(message = "Email must be a valid email address")
        @Size(max = 320, message = "Email must not exceed 320 characters")
        String email,
        @Size(max = 512, message = "Website must not exceed 512 characters")
        @ValidWebsite
        String website,
        @Size(max = 255, message = "Address line 1 must not exceed 255 characters")
        String addressLine1,
        @Size(max = 255, message = "Address line 2 must not exceed 255 characters")
        String addressLine2,
        @Size(max = 100, message = "City must not exceed 100 characters")
        String city,
        @Size(max = 100, message = "State must not exceed 100 characters")
        String state,
        @Size(max = 32, message = "Postal code must not exceed 32 characters")
        String postalCode,
        @ValidCountryCode
        String countryCode) {}
