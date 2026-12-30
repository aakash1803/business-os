package com.businessos.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Details an employee gives before using a business. */
public record CompleteOnboardingRequest(
        @NotBlank(message = "Name is required") @Size(max = 100) String firstName,
        @NotBlank(message = "Surname is required") @Size(max = 100) String lastName,
        @NotBlank(message = "Address is required") @Size(max = 255) String address,
        @NotBlank(message = "Block is required") @Size(max = 100) String block,
        @NotBlank(message = "City is required") @Size(max = 100) String city,
        @NotBlank(message = "State is required") @Size(max = 100) String state,
        @NotBlank(message = "Pincode is required")
        @Pattern(regexp = "\\s*[1-9][0-9]{5}\\s*", message = "Enter a 6-digit pincode")
        String pincode,
        @NotBlank(message = "Phone number is required")
        @Pattern(regexp = "\\s*[6-9][0-9]{9}\\s*", message = "Enter a 10-digit mobile number")
        String phone) {}
