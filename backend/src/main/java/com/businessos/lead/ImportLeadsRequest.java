package com.businessos.lead;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Numbers as pasted or read from a file, separated by new lines, commas or semicolons. */
public record ImportLeadsRequest(
        @NotBlank(message = "Enter at least one phone number")
        @Size(max = 100000, message = "Upload fewer numbers at a time")
        String numbers) {}
