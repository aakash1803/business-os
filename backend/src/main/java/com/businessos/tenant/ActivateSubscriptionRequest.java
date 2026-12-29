package com.businessos.tenant;

import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Activates a subscription with a referral code. Without {@code tenantId} it is for a business that
 * has not been created yet.
 */
public record ActivateSubscriptionRequest(
        @Size(max = 64, message = "That code is not valid") String referralCode, UUID tenantId) {}
