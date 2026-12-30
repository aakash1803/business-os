package com.businessos.sales;

import com.businessos.common.ResourceNotFoundException;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.SaleTermsSource;
import com.businessos.paypage.BillingPlan;
import com.businessos.paypage.BillingPlanRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
        List<Offering> all = offerings.findAllByTenantIdOrderByName(tenantId);
        Map<UUID, Offering> byId = all.stream()
                .collect(Collectors.toMap(Offering::getId, Function.identity()));
        // The sample everyone gets comes first, then what this plan adds.
        List<SaleTerms.Step> steps = Stream.concat(
                        all.stream()
                                .filter(Offering::isBeforePayment)
                                .sorted(Comparator.comparing(Offering::getType)),
                        plan.getServiceIds().stream()
                                .map(byId::get)
                                .filter(offering -> offering != null && !offering.isBeforePayment()))
                .map(offering -> new SaleTerms.Step(
                        offering.getName(),
                        offering.getInstructions(),
                        offering.getType(),
                        offering.getPrompt(),
                        offering.isBeforePayment()))
                .toList();
        String planName = plan.getName() == null ? "Plan " + plan.getAmount() : plan.getName();
        return new SaleTerms(
                plan.getId(),
                planName,
                null,
                plan.getAmount(),
                gstPercent(tenantId),
                List.copyOf(plan.getCostLines()),
                steps);
    }
    BigDecimal gstPercent(UUID tenantId) {
        return settings.findByTenantId(tenantId)
                .map(MoneySettings::getGstPercent)
                .orElse(MoneySettings.DEFAULT_GST);
    }
}
