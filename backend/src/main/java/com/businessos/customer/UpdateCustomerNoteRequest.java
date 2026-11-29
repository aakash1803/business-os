package com.businessos.customer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for editing an existing customer note.
 */
public record UpdateCustomerNoteRequest(
        @NotBlank(message = "Note content is required")
        @Size(max = 2000, message = "Note content must not exceed 2000 characters")
        String content) {}
