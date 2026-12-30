package com.businessos.customer;

import com.businessos.lead.LeadRepository;
import com.businessos.lead.LeadStatusView;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantProfile;
import com.businessos.tenant.TenantProfileRepository;
import com.businessos.tenant.TenantRole;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Names of the people who added customers, for one business. */
@Component
@Profile("!test")
public class CustomerAuthorNames {

    private final TenantMembershipRepository membershipRepository;
    private final TenantProfileRepository profileRepository;
    private final LeadRepository leadRepository;

    public CustomerAuthorNames(
            TenantMembershipRepository membershipRepository,
            TenantProfileRepository profileRepository,
            LeadRepository leadRepository) {
        this.leadRepository = leadRepository;
        this.membershipRepository = membershipRepository;
        this.profileRepository = profileRepository;
    }

    /** Lead status by customer ID, for the customers that are leads. */
    @Transactional(readOnly = true)
    public Map<UUID, LeadStatusView> leadStatuses(UUID tenantId, Collection<UUID> customerIds) {
        Map<UUID, LeadStatusView> statuses = new HashMap<>();
        if (!customerIds.isEmpty()) {
            leadRepository.findAllByTenantIdAndCustomerIdIn(tenantId, customerIds)
                    .forEach(lead -> statuses.put(
                            lead.getCustomerId(), LeadStatusView.of(lead.getStatus())));
        }
        return statuses;
    }

    /** Name by user ID, for everyone who has ever been a member of the business. */
    @Transactional(readOnly = true)
    public Map<UUID, String> of(UUID tenantId) {
        String ownerName = profileRepository.findByTenantId(tenantId)
                .map(TenantProfile::getOwnerName)
                .orElse(null);
        Map<UUID, String> names = new HashMap<>();
        for (TenantMembership member : membershipRepository.findAllWithUserByTenantId(tenantId)) {
            names.put(
                    member.getUserId(),
                    member.getRole() == TenantRole.OWNER && ownerName != null
                            ? ownerName
                            : member.getDisplayName());
        }
        return names;
    }
}
