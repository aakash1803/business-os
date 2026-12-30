package com.businessos.lead;

import java.time.LocalDate;
import java.util.UUID;

/**
 * The owner accepted a payment. Listeners run in the same transaction, so if one fails the payment
 * stays unconfirmed. {@code terms} is what was sold, or null when there were no plans.
 */
public record PaymentConfirmed(
        UUID tenantId,
        UUID paymentId,
        UUID leadId,
        UUID sellerMembershipId,
        LocalDate paidOn,
        SaleTerms terms) {}
