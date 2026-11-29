package com.businessos.customer;

import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.TenantService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

/**
 * Tenant-scoped customer address management service enforcing single-primary invariants.
 */
@Service
@Profile("!test")
@Validated
public class CustomerAddressService {

    private final TenantService tenantService;
    private final CustomerService customerService;
    private final CustomerAddressRepository customerAddressRepository;

    public CustomerAddressService(
            TenantService tenantService,
            CustomerService customerService,
            CustomerAddressRepository customerAddressRepository) {
        this.tenantService = tenantService;
        this.customerService = customerService;
        this.customerAddressRepository = customerAddressRepository;
    }

    @Transactional
    public CustomerAddress addAddress(
            UUID userId,
            UUID tenantId,
            UUID customerId,
            @NotNull(message = "Address type is required") AddressType addressType,
            String label,
            @NotBlank(message = "Address line 1 is required")
            @Size(max = 255, message = "Address line 1 must not exceed 255 characters")
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String postalCode,
            String countryCode,
            boolean isPrimary) {
        tenantService.requireActiveMembership(userId, tenantId);
        Objects.requireNonNull(addressType, "Address type must not be null");
        // Serialize primary address mutations on the parent Customer row to avoid partial unique index races.
        Customer customer = isPrimary
                ? customerService.requireCustomerInTenantForUpdate(tenantId, customerId)
                : customerService.requireCustomerInTenant(tenantId, customerId);

        String normalizedLine1 = CustomerValidation.requireNonBlank(
                addressLine1, "Address line 1", 255);

        if (isPrimary) {
            clearExistingPrimaryAddress(tenantId, customerId, null);
        }

        CustomerAddress address = new CustomerAddress(
                customer, addressType, normalizedLine1, isPrimary);
        applyOptionalAddressFields(
                address, label, addressLine2, city, state, postalCode, countryCode);
        return customerAddressRepository.saveAndFlush(address);
    }

    @Transactional
    public CustomerAddress updateAddress(
            UUID userId,
            UUID tenantId,
            UUID customerId,
            UUID addressId,
            @NotNull(message = "Address type is required") AddressType addressType,
            String label,
            @NotBlank(message = "Address line 1 is required")
            @Size(max = 255, message = "Address line 1 must not exceed 255 characters")
            String addressLine1,
            String addressLine2,
            String city,
            String state,
            String postalCode,
            String countryCode,
            boolean isPrimary) {
        tenantService.requireActiveMembership(userId, tenantId);
        Objects.requireNonNull(addressType, "Address type must not be null");
        if (isPrimary) {
            customerService.requireCustomerInTenantForUpdate(tenantId, customerId);
        } else {
            customerService.requireCustomerInTenant(tenantId, customerId);
        }

        CustomerAddress address = requireAddressInTenantCustomer(tenantId, customerId, addressId);
        String normalizedLine1 = CustomerValidation.requireNonBlank(
                addressLine1, "Address line 1", 255);

        if (isPrimary) {
            clearExistingPrimaryAddress(tenantId, customerId, addressId);
        }

        address.setAddressType(addressType);
        address.setAddressLine1(normalizedLine1);
        address.setPrimary(isPrimary);
        applyOptionalAddressFields(
                address, label, addressLine2, city, state, postalCode, countryCode);
        return customerAddressRepository.saveAndFlush(address);
    }

    @Transactional(readOnly = true)
    public List<CustomerAddress> listAddresses(UUID userId, UUID tenantId, UUID customerId) {
        tenantService.requireActiveMembership(userId, tenantId);
        customerService.requireCustomerInTenant(tenantId, customerId);
        return customerAddressRepository
                .findAllByTenantIdAndCustomerIdOrderByIsPrimaryDescCreatedAtAsc(
                        tenantId, customerId);
    }

    @Transactional
    public CustomerAddress changePrimaryAddress(
            UUID userId, UUID tenantId, UUID customerId, UUID addressId) {
        tenantService.requireActiveMembership(userId, tenantId);
        customerService.requireCustomerInTenantForUpdate(tenantId, customerId);

        CustomerAddress target = requireAddressInTenantCustomer(tenantId, customerId, addressId);
        clearExistingPrimaryAddress(tenantId, customerId, addressId);

        target.setPrimary(true);
        return customerAddressRepository.saveAndFlush(target);
    }

    private void clearExistingPrimaryAddress(UUID tenantId, UUID customerId, UUID targetAddressId) {
        customerAddressRepository
                .findByTenantIdAndCustomerIdAndIsPrimaryTrue(tenantId, customerId)
                .filter(existing -> targetAddressId == null
                        || !existing.getId().equals(targetAddressId))
                .ifPresent(existing -> {
                    existing.setPrimary(false);
                    // Flush demotion immediately so PostgreSQL partial unique index never sees two primaries.
                    customerAddressRepository.saveAndFlush(existing);
                });
    }

    private CustomerAddress requireAddressInTenantCustomer(
            UUID tenantId, UUID customerId, UUID addressId) {
        return customerAddressRepository
                .findByIdAndTenantIdAndCustomerId(addressId, tenantId, customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer address not found"));
    }

    private static void applyOptionalAddressFields(
            CustomerAddress address,
            String label,
            String addressLine2,
            String city,
            String state,
            String postalCode,
            String countryCode) {
        address.setLabel(CustomerValidation.normalizeOptional(label, "Label", 100));
        address.setAddressLine2(
                CustomerValidation.normalizeOptional(addressLine2, "Address line 2", 255));
        address.setCity(CustomerValidation.normalizeOptional(city, "City", 100));
        address.setState(CustomerValidation.normalizeOptional(state, "State", 100));
        address.setPostalCode(
                CustomerValidation.normalizeOptional(postalCode, "Postal code", 32));
        address.setCountryCode(CustomerValidation.normalizeCountryCode(countryCode));
    }
}
