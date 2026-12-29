package com.businessos.customer;

import com.businessos.lead.Lead;
import com.businessos.lead.LeadStatus;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

/**
 * Tenant-scoped customer CRUD, search, filtering, and lifecycle management service.
 */
@Service
@Profile("!test")
@Validated
public class CustomerService {

    private static final Set<TenantRole> LIFECYCLE_MANAGEMENT_ROLES =
            EnumSet.of(TenantRole.OWNER, TenantRole.ADMIN, TenantRole.MANAGER);

    private final TenantService tenantService;
    private final CustomerRepository customerRepository;

    public CustomerService(TenantService tenantService, CustomerRepository customerRepository) {
        this.tenantService = tenantService;
        this.customerRepository = customerRepository;
    }

    @Transactional
    public Customer createCustomer(
            UUID userId,
            UUID tenantId,
            @NotNull(message = "Customer type is required") CustomerType customerType,
            @Size(max = 255, message = "Display name must not exceed 255 characters")
            String displayName,
            String firstName,
            String lastName,
            String email,
            String phone) {
        tenantService.requireActiveMembership(userId, tenantId);
        Objects.requireNonNull(customerType, "Customer type must not be null");

        Customer customer = new Customer(
                tenantId,
                customerType,
                displayNameFor(displayName, firstName, lastName, phone),
                CustomerStatus.ACTIVE);
        applyOptionalFields(customer, firstName, lastName, email, phone);
        return customerRepository.save(customer);
    }

    @Transactional
    public Customer updateCustomer(
            UUID userId,
            UUID tenantId,
            UUID customerId,
            @NotNull(message = "Customer type is required") CustomerType customerType,
            @Size(max = 255, message = "Display name must not exceed 255 characters")
            String displayName,
            String firstName,
            String lastName,
            String email,
            String phone) {
        tenantService.requireActiveMembership(userId, tenantId);
        Objects.requireNonNull(customerType, "Customer type must not be null");

        Customer customer = requireCustomerInTenant(tenantId, customerId);
        customer.setCustomerType(customerType);
        customer.setDisplayName(displayNameFor(displayName, firstName, lastName, phone));
        applyOptionalFields(customer, firstName, lastName, email, phone);
        return customerRepository.save(customer);
    }

    @Transactional(readOnly = true)
    public Customer getCustomer(UUID userId, UUID tenantId, UUID customerId) {
        tenantService.requireActiveMembership(userId, tenantId);
        return requireCustomerInTenant(tenantId, customerId);
    }

    @Transactional(readOnly = true)
    public Page<Customer> listCustomers(
            UUID userId,
            UUID tenantId,
            CustomerType customerType,
            CustomerStatus status,
            String search,
            Pageable pageable) {
        tenantService.requireActiveMembership(userId, tenantId);

        Pageable effectivePageable = resolvePageable(pageable);
        Specification<Customer> spec = buildCustomerSpecification(
                tenantId, customerType, status, search);
        return customerRepository.findAll(spec, effectivePageable);
    }

    /** The list limited to customers whose lead has this status. */
    @Transactional(readOnly = true)
    public Page<Customer> listCustomersByLeadStatus(
            UUID userId,
            UUID tenantId,
            CustomerType customerType,
            CustomerStatus status,
            String search,
            LeadStatus leadStatus,
            Pageable pageable) {
        tenantService.requireActiveMembership(userId, tenantId);
        Specification<Customer> hasLeadStatus = (root, query, cb) -> {
            var subquery = query.subquery(UUID.class);
            var lead = subquery.from(Lead.class);
            subquery.select(lead.get("customerId"))
                    .where(cb.equal(lead.get("tenantId"), tenantId),
                            cb.equal(lead.get("status"), leadStatus));
            return root.get("id").in(subquery);
        };
        return customerRepository.findAll(
                buildCustomerSpecification(tenantId, customerType, status, search).and(hasLeadStatus),
                resolvePageable(pageable));
    }

    @Transactional
    public Customer deactivateCustomer(UUID userId, UUID tenantId, UUID customerId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, LIFECYCLE_MANAGEMENT_ROLES);
        Customer customer = requireCustomerInTenant(tenantId, customerId);
        customer.setStatus(CustomerStatus.INACTIVE);
        return customerRepository.save(customer);
    }

    @Transactional
    public Customer reactivateCustomer(UUID userId, UUID tenantId, UUID customerId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, LIFECYCLE_MANAGEMENT_ROLES);
        Customer customer = requireCustomerInTenant(tenantId, customerId);
        customer.setStatus(CustomerStatus.ACTIVE);
        return customerRepository.save(customer);
    }

    Customer requireCustomerInTenant(UUID tenantId, UUID customerId) {
        return customerRepository.findByIdAndTenantId(customerId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }

    Customer requireCustomerInTenantForUpdate(UUID tenantId, UUID customerId) {
        return customerRepository.findByIdAndTenantIdForUpdate(customerId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
    }

    /** Only the phone number has to be entered, so it names a customer who has nothing else. */
    private static String displayNameFor(
            String displayName, String firstName, String lastName, String phone) {
        String fullName = Stream.of(firstName, lastName)
                .filter(part -> part != null && !part.isBlank())
                .map(String::trim)
                .collect(Collectors.joining(" "));
        for (String candidate : new String[] {displayName, fullName, phone}) {
            if (candidate != null && !candidate.isBlank()) {
                return CustomerValidation.requireNonBlank(candidate, "Display name", 255);
            }
        }
        return CustomerValidation.requireNonBlank(displayName, "Display name", 255);
    }

    private static void applyOptionalFields(
            Customer customer,
            String firstName,
            String lastName,
            String email,
            String phone) {
        customer.setFirstName(CustomerValidation.normalizeOptional(firstName, "First name", 100));
        customer.setLastName(CustomerValidation.normalizeOptional(lastName, "Last name", 100));
        customer.setEmail(CustomerValidation.normalizeEmail(email));
        customer.setPhone(CustomerValidation.normalizeOptional(phone, "Phone", 32));
    }

    private static Pageable resolvePageable(Pageable pageable) {
        Sort defaultSort = Sort.by(Sort.Direction.ASC, "displayName");
        if (pageable == null) {
            return PageRequest.of(0, 20, defaultSort);
        }
        if (pageable.getSort().isUnsorted()) {
            return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), defaultSort);
        }
        return pageable;
    }

    private static Specification<Customer> buildCustomerSpecification(
            UUID tenantId,
            CustomerType customerType,
            CustomerStatus status,
            String search) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("tenantId"), tenantId));

            if (customerType != null) {
                predicates.add(cb.equal(root.get("customerType"), customerType));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (search != null && !search.isBlank()) {
                String escaped = escapeLike(search.trim().toLowerCase(Locale.ROOT));
                String pattern = "%" + escaped + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("displayName")), pattern, '\\'),
                        cb.like(cb.lower(root.get("email")), pattern, '\\'),
                        cb.like(cb.lower(root.get("phone")), pattern, '\\')));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLike(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
