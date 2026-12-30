package com.businessos.sales;

import com.businessos.lead.PaymentConfirmed;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantRole;
import java.math.BigDecimal;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Credits whoever sold, if they are an employee and the plan pays an incentive. */
@Component
@Profile("!test")
class IncentiveOnPayment {

    private final TenantMembershipRepository memberships;
    private final IncentiveRepository incentives;

    IncentiveOnPayment(TenantMembershipRepository memberships, IncentiveRepository incentives) {
        this.memberships = memberships;
        this.incentives = incentives;
    }

    @EventListener
    void on(PaymentConfirmed event) {
        if (event.terms() == null || event.sellerMembershipId() == null) {
            return;
        }
        BigDecimal earned = event.terms().incentive();
        boolean staff = memberships
                .findByIdAndTenantId(event.sellerMembershipId(), event.tenantId())
                .filter(member -> member.getRole() != TenantRole.OWNER)
                .isPresent();
        if (staff && earned.signum() > 0) {
            incentives.save(new Incentive(
                    event.tenantId(), event.sellerMembershipId(), event.paymentId(), earned,
                    event.paidOn()));
        }
    }
}
