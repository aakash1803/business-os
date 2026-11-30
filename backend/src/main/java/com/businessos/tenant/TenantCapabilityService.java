package com.businessos.tenant;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages predefined workspace capability enablement and runtime capability enforcement.
 */
@Service
@Profile("!test")
public class TenantCapabilityService {

    private static final Set<TenantRole> MANAGE_ROLES =
            EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN);

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantCapabilityRepository tenantCapabilityRepository;

    public TenantCapabilityService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantCapabilityRepository tenantCapabilityRepository) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.tenantCapabilityRepository = tenantCapabilityRepository;
    }

    @Transactional(readOnly = true)
    public List<CapabilityResult> listCapabilities(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);

        List<TenantCapability> existing =
                tenantCapabilityRepository.findAllByTenantIdOrderByCapabilityAsc(tenantId);
        Map<BusinessCapability, TenantCapability> byKey = new EnumMap<>(BusinessCapability.class);
        for (TenantCapability record : existing) {
            byKey.put(record.getCapability(), record);
        }

        return Arrays.stream(BusinessCapability.values())
                .map(capability -> toResult(capability, byKey.get(capability)))
                .toList();
    }

    @Transactional
    public CapabilityResult setCapabilityEnabled(
            UUID userId, UUID tenantId, BusinessCapability capability, boolean enabled) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, MANAGE_ROLES);
        if (capability == null) {
            throw new BadRequestException("Unsupported or missing capability");
        }

        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        TenantCapability entity = tenantCapabilityRepository
                .findByTenantIdAndCapabilityForUpdate(tenantId, capability)
                .orElseGet(() -> new TenantCapability(tenantId, capability, enabled));
        entity.setEnabled(enabled);
        TenantCapability saved = tenantCapabilityRepository.saveAndFlush(entity);
        return toResult(capability, saved);
    }

    @Transactional(readOnly = true)
    public void requireCapabilityEnabled(UUID tenantId, BusinessCapability capability) {
        if (capability == null) {
            throw new BadRequestException("Unsupported capability");
        }

        boolean enabled = tenantCapabilityRepository
                .findByTenantIdAndCapability(tenantId, capability)
                .map(TenantCapability::isEnabled)
                .orElse(false);
        if (!enabled) {
            throw new ConflictException(
                    "The " + labelFor(capability) + " capability is not enabled for this workspace");
        }
    }

    private static CapabilityResult toResult(
            BusinessCapability capability, TenantCapability entity) {
        return new CapabilityResult(
                capability,
                labelFor(capability),
                descriptionFor(capability),
                entity != null && entity.isEnabled(),
                entity != null ? entity.getUpdatedAt() : null);
    }

    static String labelFor(BusinessCapability capability) {
        return switch (capability) {
            case CATALOGUE -> "Products & Services";
            case ORDERS -> "Orders & Sales";
        };
    }

    static String descriptionFor(BusinessCapability capability) {
        return switch (capability) {
            case CATALOGUE ->
                "Maintain products, services, pricing, availability, and categories for this business.";
            case ORDERS ->
                "Create and manage tenant-scoped customer orders combining products and services.";
        };
    }

    public record CapabilityResult(
            BusinessCapability capability,
            String label,
            String description,
            boolean enabled,
            Instant updatedAt) {}
}
