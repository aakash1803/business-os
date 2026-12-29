package com.businessos.lead;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record RecordPaymentRequest(
        @NotNull(message = "Amount is required")
                @DecimalMin(value = "1", message = "Amount must be at least 1")
                @Digits(integer = 8, fraction = 2, message = "Enter a valid amount")
                BigDecimal amount,
        @Size(max = 2000, message = "Note must not exceed 2000 characters") String note) {}
