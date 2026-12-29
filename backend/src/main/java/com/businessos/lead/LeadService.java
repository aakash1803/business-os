package com.businessos.lead;

import com.businessos.common.BadRequestException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.Customer;
import com.businessos.customer.CustomerAuthorNames;
import com.businessos.customer.CustomerRepository;
import com.businessos.customer.CustomerStatus;
import com.businessos.customer.CustomerType;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Uploading, listing and assigning leads. The owner works with all of them; everyone else sees only
 * the leads assigned to them. Every lead is also a customer, so its history can be read from there.
 */
@Service
@Profile("!test")
public class LeadService {

    static final int MAX_NUMBERS_PER_UPLOAD = 5000;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<TenantRole> OWNER_ONLY = EnumSet.of(TenantRole.OWNER);

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository membershipRepository;
    private final CustomerRepository customerRepository;
    private final CustomerAuthorNames authorNames;
    private final LeadRepository leadRepository;
    private final LeadActivityRepository activityRepository;
    private final LeadImportRepository importRepository;

    public LeadService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository membershipRepository,
            CustomerRepository customerRepository,
            CustomerAuthorNames authorNames,
            LeadRepository leadRepository,
            LeadActivityRepository activityRepository,
            LeadImportRepository importRepository) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.membershipRepository = membershipRepository;
        this.customerRepository = customerRepository;
        this.authorNames = authorNames;
        this.leadRepository = leadRepository;
        this.activityRepository = activityRepository;
        this.importRepository = importRepository;
    }

    @Transactional
    public ImportLeadsResponse importNumbers(UUID userId, UUID tenantId, String numbers) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        List<String> entries = numbers.lines()
                .flatMap(line -> java.util.Arrays.stream(line.split("[,;\\t]")))
                .map(String::trim)
                .filter(entry -> !entry.isEmpty())
                .toList();
        if (entries.size() > MAX_NUMBERS_PER_UPLOAD) {
            throw new BadRequestException(
                    "Upload at most " + MAX_NUMBERS_PER_UPLOAD + " numbers at a time");
        }

        Set<String> phones = new LinkedHashSet<>();
        List<String> invalid = new ArrayList<>();
        int repeated = 0;
        for (String entry : entries) {
            var phone = PhoneNumbers.normalize(entry);
            if (phone.isEmpty()) {
                invalid.add(entry);
            } else if (!phones.add(phone.get())) {
                repeated++;
            }
        }

        // One upload at a time for a business, so two cannot add the same number.
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        int duplicate = repeated;
        if (!phones.isEmpty()) {
            List<String> existing = leadRepository.findExistingPhones(tenantId, phones);
            duplicate += existing.size();
            existing.forEach(phones::remove);
        }
        addLeads(tenantId, phones);
        importRepository.save(new LeadImport(
                tenantId, entries.size(), phones.size(), duplicate, invalid.size()));
        return new ImportLeadsResponse(
                phones.size(), duplicate, invalid.size(), invalid.stream().limit(20).toList());
    }

    @Transactional(readOnly = true)
    public Page<LeadResponse> list(
            UUID userId,
            UUID tenantId,
            UUID assignee,
            boolean pool,
            String search,
            int page,
            int size) {
        TenantRole role = tenantService.requireActiveMembership(userId, tenantId);
        if (role != TenantRole.OWNER) {
            // Whatever was asked for, an employee gets only their own leads.
            assignee = membershipRepository.findByTenantIdAndUserId(tenantId, userId)
                    .orElseThrow()
                    .getId();
            pool = false;
        }
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("Invalid page");
        }
        String digits = search == null ? "" : search.replaceAll("[^0-9]", "");
        Map<UUID, String> names = memberNames(tenantId);
        return leadRepository
                .search(
                        tenantId,
                        assignee,
                        pool,
                        "%" + digits + "%",
                        PageRequest.of(page, size, Sort.by("createdAt").descending().and(Sort.by("id"))))
                .map(lead -> toResponse(lead, names));
    }

    @Transactional(readOnly = true)
    public List<LeadAssignee> assignees(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        return membershipRepository.findAllWithUserByTenantId(tenantId).stream()
                .filter(LeadService::canHoldLeads)
                .map(member -> new LeadAssignee(member.getId(), member.getDisplayName()))
                .toList();
    }

    @Transactional
    public void assign(UUID userId, UUID tenantId, List<UUID> leadIds, UUID membershipId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, OWNER_ONLY);
        if (membershipId != null) {
            membershipRepository.findByIdAndTenantId(membershipId, tenantId)
                    .filter(LeadService::canHoldLeads)
                    .orElseThrow(() -> new BadRequestException("Choose an active employee"));
        }
        Set<UUID> ids = new LinkedHashSet<>(leadIds);
        List<Lead> leads = leadRepository.findAllForUpdate(tenantId, ids);
        if (leads.size() != ids.size()) {
            throw new ResourceNotFoundException("Lead not found");
        }
        for (Lead lead : leads) {
            if (java.util.Objects.equals(lead.getAssignedMembershipId(), membershipId)) {
                continue;
            }
            lead.assignTo(membershipId);
            activityRepository.save(new LeadActivity(
                    tenantId,
                    lead.getId(),
                    membershipId != null ? LeadActivityType.ASSIGNED : LeadActivityType.UNASSIGNED,
                    membershipId));
        }
    }

    /** Readable by every member, like the customer it belongs to. */
    @Transactional(readOnly = true)
    public LeadHistoryResponse historyForCustomer(UUID userId, UUID tenantId, UUID customerId) {
        tenantService.requireActiveMembership(userId, tenantId);
        customerRepository.findByIdAndTenantId(customerId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        Lead lead = leadRepository
                .findFirstByTenantIdAndCustomerIdOrderByCreatedAt(tenantId, customerId)
                .orElse(null);
        if (lead == null) {
            return new LeadHistoryResponse(null, List.of());
        }
        Map<UUID, String> members = memberNames(tenantId);
        Map<UUID, String> users = authorNames.of(tenantId);
        return new LeadHistoryResponse(
                toResponse(lead, members),
                activityRepository.findAllByLeadIdOrderByCreatedAtDesc(lead.getId()).stream()
                        .map(activity -> new LeadHistoryResponse.Entry(
                                activity.getType(),
                                members.get(activity.getMembershipId()),
                                users.get(activity.getCreatedBy()),
                                activity.getCreatedAt()))
                        .toList());
    }

    /** Creates a lead for each number, with a customer for any number that has none. */
    private void addLeads(UUID tenantId, Set<String> phones) {
        if (phones.isEmpty()) {
            return;
        }
        Map<String, UUID> customers = new HashMap<>();
        Set<String> digits =
                phones.stream().map(PhoneNumbers::lastTenDigits).collect(Collectors.toSet());
        // Oldest first, so the oldest customer with a number is the one linked.
        for (Customer customer : customerRepository.findAllByPhoneDigits(tenantId, digits)) {
            PhoneNumbers.normalize(customer.getPhone())
                    .ifPresent(phone -> customers.putIfAbsent(phone, customer.getId()));
        }
        for (String phone : phones) {
            UUID customerId = customers.get(phone);
            if (customerId == null) {
                Customer customer =
                        new Customer(tenantId, CustomerType.PERSON, phone, CustomerStatus.ACTIVE);
                customer.setPhone(phone);
                customerId = customerRepository.save(customer).getId();
            }
            Lead lead = leadRepository.save(
                    new Lead(tenantId, phone, LeadSource.OWNER_UPLOAD, customerId));
            activityRepository.save(
                    new LeadActivity(tenantId, lead.getId(), LeadActivityType.ADDED, null));
        }
    }

    private static boolean canHoldLeads(TenantMembership member) {
        return member.getRole() != TenantRole.OWNER
                && member.getStatus() == TenantMembershipStatus.ACTIVE;
    }

    private Map<UUID, String> memberNames(UUID tenantId) {
        Map<UUID, String> names = new HashMap<>();
        membershipRepository.findAllWithUserByTenantId(tenantId)
                .forEach(member -> names.put(member.getId(), member.getDisplayName()));
        return names;
    }

    private static LeadResponse toResponse(Lead lead, Map<UUID, String> names) {
        return new LeadResponse(
                lead.getId(),
                lead.getPhone(),
                lead.getSource(),
                lead.getStatus(),
                lead.getAssignedMembershipId(),
                names.get(lead.getAssignedMembershipId()),
                lead.getCustomerId(),
                lead.getNextFollowUpDate(),
                lead.getCreatedAt());
    }
}
