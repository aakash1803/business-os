package com.businessos.paypage;

import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.customer.CustomerAuthorNames;
import com.businessos.tenant.Tenant;
import com.businessos.tenant.TenantMembership;
import com.businessos.tenant.TenantMembershipRepository;
import com.businessos.tenant.TenantMembershipStatus;
import com.businessos.tenant.TenantRepository;
import com.businessos.tenant.TenantRole;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantStatus;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payment links. Only the owner decides where money goes; every such change is written down.
 */
@Service
@Profile("!test")
public class PayPageService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final TenantMembershipRepository membershipRepository;
    private final CustomerAuthorNames authorNames;
    private final PaymentAccountRepository accounts;
    private final BillingPlanRepository plans;
    private final PayLinkRepository links;
    private final PaymentAccountChangeRepository changes;

    public PayPageService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            TenantMembershipRepository membershipRepository,
            CustomerAuthorNames authorNames,
            PaymentAccountRepository accounts,
            BillingPlanRepository plans,
            PayLinkRepository links,
            PaymentAccountChangeRepository changes) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.membershipRepository = membershipRepository;
        this.authorNames = authorNames;
        this.accounts = accounts;
        this.plans = plans;
        this.links = links;
        this.changes = changes;
    }

    @Transactional(readOnly = true)
    public PayPageSettings settings(UUID userId, UUID tenantId) {
        requireOwner(userId, tenantId);
        Map<UUID, PayLink> byMember = links.findAllByTenantId(tenantId).stream()
                .collect(Collectors.toMap(PayLink::getMembershipId, Function.identity()));
        Map<UUID, String> names = authorNames.of(tenantId);
        return new PayPageSettings(
                accounts.findAllByTenantIdOrderByCreatedAt(tenantId).stream()
                        .map(a -> new PayPageSettings.Account(
                                a.getId(), a.getLabel(), a.getPayeeName(), a.getUpiId()))
                        .toList(),
                plans.findAllByTenantIdOrderByCreatedAt(tenantId).stream().map(PlanView::of).toList(),
                membershipRepository.findAllWithUserByTenantId(tenantId).stream()
                        .filter(m -> m.getRole() != TenantRole.OWNER
                                && m.getStatus() == TenantMembershipStatus.ACTIVE)
                        .map(m -> {
                            PayLink link = byMember.get(m.getId());
                            boolean ready = link != null && link.getAccountId() != null;
                            return new PayPageSettings.Employee(
                                    m.getId(),
                                    m.getDisplayName(),
                                    ready ? link.getAccountId() : null,
                                    ready ? link.getToken() : null);
                        })
                        .toList(),
                changes.findTop20ByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                        .map(c -> new PayPageSettings.Change(
                                c.getDescription(), names.get(c.getCreatedBy()), c.getCreatedAt()))
                        .toList());
    }

    @Transactional
    public void saveAccount(UUID userId, UUID tenantId, UUID accountId, AccountRequest request) {
        requireOwner(userId, tenantId);
        PaymentAccount account =
                accountId == null ? new PaymentAccount(tenantId) : account(tenantId, accountId);
        String before = account.getUpiId();
        String upiId = request.upiId().trim();
        account.change(request.label().trim(), request.payeeName().trim(), upiId);
        accounts.save(account);
        String what = accountId == null
                ? "Added account " + account.getLabel() + " (" + upiId + ")"
                : "Edited account " + account.getLabel() + ": " + before + " to " + upiId
                        + ", payee " + account.getPayeeName();
        record(tenantId, what);
    }

    @Transactional
    public void deleteAccount(UUID userId, UUID tenantId, UUID accountId) {
        requireOwner(userId, tenantId);
        PaymentAccount account = account(tenantId, accountId);
        if (links.existsByAccountId(accountId)) {
            throw new ConflictException("Move its employees to another account first");
        }
        accounts.delete(account);
        record(tenantId, "Removed account " + account.getLabel() + " (" + account.getUpiId() + ")");
    }

    @Transactional
    public void assign(UUID userId, UUID tenantId, UUID membershipId, UUID accountId) {
        requireOwner(userId, tenantId);
        TenantMembership member = membershipRepository.findByIdAndTenantId(membershipId, tenantId)
                .filter(m -> m.getRole() != TenantRole.OWNER)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found"));
        PaymentAccount account = accountId == null ? null : account(tenantId, accountId);
        PayLink link = links.findByMembershipId(membershipId)
                .orElseGet(() -> new PayLink(tenantId, membershipId, newToken()));
        if (Objects.equals(link.getAccountId(), accountId)) {
            return;
        }
        link.use(accountId);
        links.save(link);
        record(tenantId, member.getDisplayName()
                + (account == null
                        ? " no longer has an account"
                        : " now collects into " + account.getLabel() + " (" + account.getUpiId() + ")"));
    }

    @Transactional
    public void savePlan(UUID userId, UUID tenantId, UUID planId, PlanRequest request) {
        requireOwner(userId, tenantId);
        BillingPlan plan = planId == null ? new BillingPlan(tenantId) : plan(tenantId, planId);
        List<String> features = Objects.requireNonNullElse(request.features(), List.<String>of());
        plan.change(
                blankToNull(request.name()),
                request.amount(),
                features.stream()
                        .filter(f -> f != null && !f.isBlank())
                        .map(f -> f.strip().replaceAll("\\R", " "))
                        .collect(Collectors.joining("\n")),
                blankToNull(request.buttonLabel()));
        plans.save(plan);
    }

    @Transactional
    public void deletePlan(UUID userId, UUID tenantId, UUID planId) {
        requireOwner(userId, tenantId);
        plans.delete(plan(tenantId, planId));
    }

    @Transactional(readOnly = true)
    public MyPayLink myLink(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembership(userId, tenantId);
        return membershipRepository.findByTenantIdAndUserId(tenantId, userId)
                .flatMap(m -> links.findByMembershipId(m.getId()))
                .filter(link -> link.getAccountId() != null)
                .map(link -> new MyPayLink(
                        link.getToken(), account(tenantId, link.getAccountId()).getLabel()))
                .orElse(new MyPayLink(null, null));
    }

    /** For anyone holding a link. A link stops working when its employee is no longer active. */
    @Transactional(readOnly = true)
    public PublicPayPage publicPage(String token) {
        PayLink link = links.findByToken(token)
                .filter(found -> found.getAccountId() != null)
                .filter(found -> membershipRepository
                        .findByIdAndTenantId(found.getMembershipId(), found.getTenantId())
                        .filter(m -> m.getStatus() == TenantMembershipStatus.ACTIVE)
                        .isPresent())
                .orElseThrow(PayPageService::noSuchLink);
        Tenant tenant = tenantRepository.findById(link.getTenantId())
                .filter(t -> t.getStatus() == TenantStatus.ACTIVE)
                .orElseThrow(PayPageService::noSuchLink);
        PaymentAccount account = account(link.getTenantId(), link.getAccountId());
        return new PublicPayPage(
                tenant.getName(),
                account.getPayeeName(),
                account.getUpiId(),
                plans.findAllByTenantIdOrderByCreatedAt(link.getTenantId()).stream()
                        .map(PlanView::of)
                        .toList());
    }

    private static ResourceNotFoundException noSuchLink() {
        return new ResourceNotFoundException("This payment link is not available");
    }

    private void requireOwner(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, EnumSet.of(TenantRole.OWNER));
    }

    private PaymentAccount account(UUID tenantId, UUID id) {
        return accounts.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));
    }

    private BillingPlan plan(UUID tenantId, UUID id) {
        return plans.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Plan not found"));
    }

    private void record(UUID tenantId, String description) {
        changes.save(new PaymentAccountChange(tenantId, description));
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    /** Long enough that links cannot be guessed. */
    private static String newToken() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
