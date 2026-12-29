package com.businessos.tenant;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Grants subscriptions by referral code. Online payment is not connected yet. */
@Service
@Profile("!test")
public class SubscriptionService {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository tenantMembershipRepository;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final ReferralCodeRepository referralCodeRepository;

    public SubscriptionService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository tenantMembershipRepository,
            TenantSubscriptionRepository subscriptionRepository,
            ReferralCodeRepository referralCodeRepository) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.tenantMembershipRepository = tenantMembershipRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.referralCodeRepository = referralCodeRepository;
    }

    @Transactional
    public void activate(UUID userId, String rawCode, UUID tenantId) {
        tenantService.requireActiveUser(userId);
        if (tenantId != null) {
            requireOwnerOfUnsubscribedTenant(userId, tenantId);
        } else if (subscriptionRepository.existsByUserIdAndTenantIdIsNull(userId)) {
            throw new ConflictException("You already have access to create a business");
        }

        String code = rawCode == null ? "" : rawCode.trim().toUpperCase(Locale.ROOT);
        if (code.isEmpty()) {
            throw new BadRequestException("Enter a referral code");
        }

        ReferralCode referralCode = referralCodeRepository.findByCodeForUpdate(code)
                .filter(candidate -> candidate.isUsableAt(Instant.now()))
                .orElseThrow(() -> new BadRequestException("That code is not valid"));
        if (subscriptionRepository.existsByUserIdAndReferralCode(userId, code)) {
            throw new ConflictException("You have already used this code");
        }
        Integer limit = referralCode.getMaxRedemptions();
        if (limit != null && subscriptionRepository.countByReferralCode(code) >= limit) {
            throw new BadRequestException("That code is not valid");
        }
        subscriptionRepository.saveAndFlush(new TenantSubscription(
                userId, tenantId, TenantSubscription.Source.CODE, code));
    }

    private void requireOwnerOfUnsubscribedTenant(UUID userId, UUID tenantId) {
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        tenantMembershipRepository.findByTenantIdAndUserId(tenantId, userId)
                .filter(m -> m.getStatus() == TenantMembershipStatus.ACTIVE
                        && m.getRole() == TenantRole.OWNER)
                .orElseThrow(() -> new AccessDeniedException(
                        "Only the owner can activate this business"));
        if (!subscriptionRepository.findSubscribedTenantIds(List.of(tenantId), Instant.now()).isEmpty()) {
            throw new ConflictException("This business is already active");
        }
    }
}
