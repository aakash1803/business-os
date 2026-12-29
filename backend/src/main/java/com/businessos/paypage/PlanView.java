package com.businessos.paypage;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record PlanView(
        UUID id, String name, BigDecimal amount, List<String> features, String buttonLabel) {

    static PlanView of(BillingPlan plan) {
        return new PlanView(
                plan.getId(),
                plan.getName(),
                plan.getAmount(),
                plan.getFeatures().lines().toList(),
                plan.getButtonLabel());
    }
}
