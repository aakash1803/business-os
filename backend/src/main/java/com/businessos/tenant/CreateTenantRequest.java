package com.businessos.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

/**
 * Request payload for creating a new tenant workspace. Values are trimmed, and blank ones become
 * null, before validation.
 */
public record CreateTenantRequest(
        @NotBlank(message = "Business name must not be blank")
        @Size(max = 255, message = "Business name must not exceed 255 characters")
        String name,
        BusinessType businessType,
        @NotBlank(message = "Owner name is required")
        @Size(max = 255, message = "Owner name must not exceed 255 characters")
        String ownerName,
        @NotBlank(message = "Mobile number is required")
        @Pattern(regexp = "[6-9][0-9]{9}", message = "Enter a 10-digit mobile number")
        String mobileNumber,
        @NotBlank(message = "Business address is required")
        @Size(max = 255, message = "Business address must not exceed 255 characters")
        String address,
        @NotBlank(message = "City is required")
        @Size(max = 100, message = "City must not exceed 100 characters")
        String city,
        @NotBlank(message = "State is required")
        @Size(max = 100, message = "State must not exceed 100 characters")
        String state,
        @NotBlank(message = "Pincode is required")
        @Pattern(regexp = "[1-9][0-9]{5}", message = "Enter a 6-digit pincode")
        String pincode,
        @Pattern(regexp = "[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]{3}", message = "Enter a valid GST number")
        String gstNumber,
        @Pattern(regexp = "[A-Z]{5}[0-9]{4}[A-Z]", message = "Enter a valid PAN number")
        String panNumber,
        @Pattern(regexp = "[0-9]{12}", message = "Enter a 12-digit Aadhaar number")
        String aadhaarNumber) {

    public CreateTenantRequest {
        ownerName = clean(ownerName);
        mobileNumber = clean(mobileNumber);
        address = clean(address);
        city = clean(city);
        state = clean(state);
        pincode = clean(pincode);
        gstNumber = upper(clean(gstNumber));
        panNumber = upper(clean(panNumber));
        aadhaarNumber = clean(aadhaarNumber);
        businessType = businessType == null ? BusinessType.OTHER : businessType;
    }

    /** A business without owner details, for internal callers. The API requires the details. */
    public CreateTenantRequest(String name, BusinessType businessType) {
        this(name, businessType, null, null, null, null, null, null, null, null, null);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String upper(String value) {
        return value == null ? null : value.toUpperCase(Locale.ROOT);
    }
}
