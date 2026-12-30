package com.businessos.lead;

import java.util.UUID;

public record LeadStatusView(
        UUID id,
        String name,
        StatusCategory category,
        BuiltInStatus builtIn,
        boolean takesPayment,
        boolean retired) {

    public static LeadStatusView of(LeadStatus status) {
        return status == null
                ? null
                : new LeadStatusView(
                        status.getId(),
                        status.getName(),
                        status.getCategory(),
                        status.getBuiltIn(),
                        status.isTakesPayment(),
                        status.isRetired());
    }
}
