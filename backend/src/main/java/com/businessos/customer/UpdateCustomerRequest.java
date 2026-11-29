package com.businessos.customer;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating a customer's mutable identity and contact fields.
 */
public record UpdateCustomerRequest(
        @NotNull(message = "Customer type is required")
        CustomerType customerType,
        @NotBlank(message = "Display name is required")
        @Size(max = 255, message = "Display name must not exceed 255 characters")
        String displayName,
        @Size(max = 100, message = "First name must not exceed 100 characters")
        String firstName,
        @Size(max = 100, message = "Last name must not exceed 100 characters")
        String lastName,
        @Email(message = "Email must be a valid email address")
        @Size(max = 320, message = "Email must not exceed 320 characters")
        String email,
        @Size(max = 32, message = "Phone must not exceed 32 characters")
        String phone) {}
