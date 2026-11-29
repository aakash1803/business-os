package com.businessos.customer;

import com.businessos.tenant.ValidCountryCode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating an existing customer address.
 */
public record UpdateCustomerAddressRequest(
        @NotNull(message = "Address type is required")
        AddressType addressType,
        @Size(max = 100, message = "Label must not exceed 100 characters")
        String label,
        @NotBlank(message = "Address line 1 is required")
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
        String countryCode,
        Boolean isPrimary) {}
