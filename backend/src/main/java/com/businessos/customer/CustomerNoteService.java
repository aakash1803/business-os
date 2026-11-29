package com.businessos.customer;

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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

/**
 * Tenant-scoped customer note service enforcing role restrictions on note deletion.
 */
@Service
@Profile("!test")
@Validated
public class CustomerNoteService {

    private static final Set<TenantRole> NOTE_DELETE_ROLES =
            EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MANAGER);

    private final TenantService tenantService;
    private final CustomerService customerService;
    private final CustomerNoteRepository customerNoteRepository;

    public CustomerNoteService(
            TenantService tenantService,
            CustomerService customerService,
            CustomerNoteRepository customerNoteRepository) {
        this.tenantService = tenantService;
        this.customerService = customerService;
        this.customerNoteRepository = customerNoteRepository;
    }

    @Transactional
    public CustomerNote createNote(
            UUID userId,
            UUID tenantId,
            UUID customerId,
            @NotBlank(message = "Note content is required")
            @Size(max = 2000, message = "Note content must not exceed 2000 characters")
            String content) {
        tenantService.requireActiveMembership(userId, tenantId);
        Customer customer = customerService.requireCustomerInTenant(tenantId, customerId);

        String normalizedContent = CustomerValidation.requireNonBlank(
                content, "Note content", 2000);
        return customerNoteRepository.save(new CustomerNote(customer, normalizedContent));
    }

    @Transactional
    public CustomerNote editNote(
            UUID userId,
            UUID tenantId,
            UUID customerId,
            UUID noteId,
            @NotBlank(message = "Note content is required")
            @Size(max = 2000, message = "Note content must not exceed 2000 characters")
            String content) {
        tenantService.requireActiveMembership(userId, tenantId);
        customerService.requireCustomerInTenant(tenantId, customerId);

        CustomerNote note = requireNoteInTenantCustomer(tenantId, customerId, noteId);
        note.setContent(CustomerValidation.requireNonBlank(content, "Note content", 2000));
        return customerNoteRepository.save(note);
    }

    @Transactional(readOnly = true)
    public List<CustomerNote> listNotes(UUID userId, UUID tenantId, UUID customerId) {
        tenantService.requireActiveMembership(userId, tenantId);
        customerService.requireCustomerInTenant(tenantId, customerId);
        return customerNoteRepository.findAllByTenantIdAndCustomerIdOrderByCreatedAtDesc(
                tenantId, customerId);
    }

    @Transactional
    public void deleteNote(UUID userId, UUID tenantId, UUID customerId, UUID noteId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, NOTE_DELETE_ROLES);
        customerService.requireCustomerInTenant(tenantId, customerId);

        CustomerNote note = requireNoteInTenantCustomer(tenantId, customerId, noteId);
        customerNoteRepository.delete(note);
    }

    private CustomerNote requireNoteInTenantCustomer(UUID tenantId, UUID customerId, UUID noteId) {
        return customerNoteRepository
                .findByIdAndTenantIdAndCustomerId(noteId, tenantId, customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer note not found"));
    }
}
