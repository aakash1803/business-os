package com.businessos.lead;

import java.util.UUID;

/** Looks up what is on sale. */
public interface SaleTermsSource {

    boolean hasPlans(UUID tenantId);

    /** Fails if the business has no such plan. */
    SaleTerms termsFor(UUID tenantId, UUID planId);
}
