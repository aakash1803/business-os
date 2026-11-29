package com.businessos.customer;

import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

/**
 * Tenant-scoped tag definition and customer-tag assignment service.
 */
@Service
@Profile("!test")
@Validated
public class CustomerTagService {

    private static final Set<TenantRole> TAG_MANAGEMENT_ROLES =
            EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MANAGER);

    private final TenantService tenantService;
    private final CustomerService customerService;
    private final CustomerTagRepository customerTagRepository;
    private final CustomerTagMappingRepository customerTagMappingRepository;

    public CustomerTagService(
            TenantService tenantService,
            CustomerService customerService,
            CustomerTagRepository customerTagRepository,
            CustomerTagMappingRepository customerTagMappingRepository) {
        this.tenantService = tenantService;
        this.customerService = customerService;
        this.customerTagRepository = customerTagRepository;
        this.customerTagMappingRepository = customerTagMappingRepository;
    }

    @Transactional
    public CustomerTag createTag(
            UUID userId,
            UUID tenantId,
            @NotBlank(message = "Tag name is required")
            @Size(max = 64, message = "Tag name must not exceed 64 characters")
            String name,
            String color) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, TAG_MANAGEMENT_ROLES);

        String normalizedName = CustomerValidation.requireNonBlank(name, "Tag name", 64);
        String normalizedColor = CustomerValidation.normalizeHexColor(color);

        if (customerTagRepository.findByTenantIdAndNameIgnoreCase(tenantId, normalizedName)
                .isPresent()) {
            throw new ConflictException("Customer tag with this name already exists");
        }

        try {
            return customerTagRepository.saveAndFlush(
                    new CustomerTag(tenantId, normalizedName, normalizedColor));
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Customer tag with this name already exists", ex);
        }
    }

    @Transactional
    public CustomerTag updateTag(
            UUID userId,
            UUID tenantId,
            UUID tagId,
            @NotBlank(message = "Tag name is required")
            @Size(max = 64, message = "Tag name must not exceed 64 characters")
            String name,
            String color) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, TAG_MANAGEMENT_ROLES);

        CustomerTag tag = requireTagInTenant(tenantId, tagId);
        String normalizedName = CustomerValidation.requireNonBlank(name, "Tag name", 64);
        String normalizedColor = CustomerValidation.normalizeHexColor(color);

        customerTagRepository.findByTenantIdAndNameIgnoreCase(tenantId, normalizedName)
                .filter(existing -> !existing.getId().equals(tagId))
                .ifPresent(existing -> {
                    throw new ConflictException("Customer tag with this name already exists");
                });

        tag.setName(normalizedName);
        tag.setColor(normalizedColor);

        try {
            return customerTagRepository.saveAndFlush(tag);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Customer tag with this name already exists", ex);
        }
    }

    @Transactional
    public void deleteTag(UUID userId, UUID tenantId, UUID tagId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, TAG_MANAGEMENT_ROLES);
        CustomerTag tag = requireTagInTenant(tenantId, tagId);

        customerTagMappingRepository.deleteAllByTenantIdAndTagId(tenantId, tagId);
        customerTagRepository.delete(tag);
    }

    @Transactional(readOnly = true)
    public List<CustomerTag> listTags(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        return customerTagRepository.findAllByTenantIdOrderByNameAsc(tenantId);
    }

    @Transactional
    public CustomerTagMapping assignTagToCustomer(
            UUID userId, UUID tenantId, UUID customerId, UUID tagId) {
        tenantService.requireActiveMembership(userId, tenantId);
        Customer customer = customerService.requireCustomerInTenant(tenantId, customerId);
        CustomerTag tag = requireTagInTenant(tenantId, tagId);

        if (customerTagMappingRepository.existsByTenantIdAndCustomerIdAndTagId(
                tenantId, customerId, tagId)) {
            throw new ConflictException("Tag is already assigned to this customer");
        }

        try {
            return customerTagMappingRepository.saveAndFlush(
                    new CustomerTagMapping(customer, tag));
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Tag is already assigned to this customer", ex);
        }
    }

    @Transactional
    public void removeTagFromCustomer(UUID userId, UUID tenantId, UUID customerId, UUID tagId) {
        tenantService.requireActiveMembership(userId, tenantId);
        customerService.requireCustomerInTenant(tenantId, customerId);

        CustomerTagMapping mapping = customerTagMappingRepository
                .findByTenantIdAndCustomerIdAndTagId(tenantId, customerId, tagId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer tag assignment not found"));
        customerTagMappingRepository.delete(mapping);
    }

    @Transactional(readOnly = true)
    public List<CustomerTag> listCustomerTags(UUID userId, UUID tenantId, UUID customerId) {
        tenantService.requireActiveMembership(userId, tenantId);
        customerService.requireCustomerInTenant(tenantId, customerId);
        return customerTagMappingRepository.findAssignedTagsByTenantIdAndCustomerId(
                tenantId, customerId);
    }

    private CustomerTag requireTagInTenant(UUID tenantId, UUID tagId) {
        return customerTagRepository.findByIdAndTenantId(tagId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer tag not found"));
    }
}
