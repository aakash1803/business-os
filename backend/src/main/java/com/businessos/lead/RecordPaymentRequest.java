package com.businessos.lead;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * What the seller says was received. With a plan the amount is its price unless another is typed;
 * {@code reference} is the UPI reference, or however else the client paid.
 */
public record RecordPaymentRequest(
        @DecimalMin(value = "1", message = "Amount must be at least 1")
                @Digits(integer = 8, fraction = 2, message = "Enter a valid amount")
                BigDecimal amount,
        UUID planId,
        @Size(max = 2000, message = "Note must not exceed 2000 characters") String note,
        @Size(max = 100, message = "Reference must not exceed 100 characters") String reference) {}
