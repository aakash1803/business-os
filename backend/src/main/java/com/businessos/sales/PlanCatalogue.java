package com.businessos.sales;

import com.businessos.common.ResourceNotFoundException;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.SaleTermsSource;
import com.businessos.paypage.BillingPlan;
import com.businessos.paypage.BillingPlanRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Turns a plan into the terms a payment keeps. */
@Component
@Profile("!test")
public class PlanCatalogue implements SaleTermsSource {

    private final BillingPlanRepository plans;
    private final OfferingRepository offerings;
    private final MoneySettingsRepository settings;

    public PlanCatalogue(
            BillingPlanRepository plans,
            OfferingRepository offerings,
            MoneySettingsRepository settings) {
        this.plans = plans;
        this.offerings = offerings;
        this.settings = settings;
    }

    @Override
    public boolean hasPlans(UUID tenantId) {
        return !plans.findAllByTenantIdOrderByCreatedAt(tenantId).isEmpty();
    }

    @Override
    public SaleTerms termsFor(UUID tenantId, UUID planId) {
        BillingPlan plan = plans.findByIdAndTenantId(planId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Plan not found"));
        return terms(tenantId, plan);
    }

    SaleTerms terms(UUID tenantId, BillingPlan plan) {
        Offering offering = plan.getServiceId() == null
                ? null
                : offerings.findByIdAndTenantId(plan.getServiceId(), tenantId).orElse(null);
        String planName = plan.getName() == null ? "Plan " + plan.getAmount() : plan.getName();
        return new SaleTerms(
                plan.getId(),
                planName,
                offering == null ? null : offering.getName(),
                plan.getAmount(),
                gstPercent(tenantId),
                List.copyOf(plan.getCostLines()),
                offering == null ? List.of() : List.copyOf(offering.getSteps()));
    }

    BigDecimal gstPercent(UUID tenantId) {
        return settings.findByTenantId(tenantId)
                .map(MoneySettings::getGstPercent)
                .orElse(MoneySettings.DEFAULT_GST);
    }
}
