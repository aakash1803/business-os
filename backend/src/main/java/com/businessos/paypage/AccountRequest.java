package com.businessos.paypage;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;

public record AccountRequest(
        @NotBlank(message = "Give the account a name") @Size(max = 100) String label,
        @NotBlank(message = "Payee name is required") @Size(max = 100) String payeeName,
        @NotBlank(message = "UPI ID is required")
                @Size(max = 321)
                @Pattern(
                        regexp = "\\s*[A-Za-z0-9._-]{2,256}@[A-Za-z][A-Za-z0-9]{1,63}\\s*",
                        message = "Enter a UPI ID such as name@bank")
                String upiId) {}
