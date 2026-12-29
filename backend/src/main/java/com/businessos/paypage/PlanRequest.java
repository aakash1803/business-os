package com.businessos.paypage;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public record PlanRequest(
        @Size(max = 100) String name,
        @NotNull(message = "Amount is required")
                @DecimalMin(value = "1", message = "Amount must be at least 1")
                @Digits(integer = 8, fraction = 2, message = "Enter a valid amount")
                BigDecimal amount,
        @Size(max = 12, message = "List up to 12 points") List<@Size(max = 150) String> features,
        @Size(max = 60) String buttonLabel) {}
