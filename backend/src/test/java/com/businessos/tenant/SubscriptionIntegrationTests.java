package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Runs with the subscription rule on. Every test rolls back, so no data is left or removed. */
@SpringBootTest(properties = "app.billing.required=true")
@ActiveProfiles("integration")
@Transactional
class SubscriptionIntegrationTests {

    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository tenantMembershipRepository;
    @Autowired private TenantService tenantService;
    @Autowired private TenantProfileRepository tenantProfileRepository;
    @Autowired private SubscriptionService subscriptionService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void addCode() {
        jdbcTemplate.update("INSERT INTO referral_code (code) VALUES ('TESTCODE')");
    }

    @Test
    void theSeededCodeNoLongerWorks() {
        UUID userId = saveUser().getId();

        assertThatThrownBy(() -> subscriptionService.activate(userId, "DEVTRIQ18", null))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void referralCodePaysForExactlyOneBusinessAndWorksOncePerPerson() {
        UUID userId = saveUser().getId();
        CreateTenantRequest request = new CreateTenantRequest("Paid Salon", BusinessType.SALON);

        assertThatThrownBy(() -> tenantService.createTenant(userId, request))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> subscriptionService.activate(userId, "NOPE", null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> subscriptionService.activate(userId, null, null))
                .isInstanceOf(BadRequestException.class);

        subscriptionService.activate(userId, "  testcode ", null);
        UUID tenantId = tenantService.createTenant(userId, request).tenantId();

        assertThat(tenantService.getTenantContext(userId, tenantId).name()).isEqualTo("Paid Salon");
        assertThat(tenantService.listWorkspaces(userId).inactiveTenantIds()).isEmpty();
        assertThatThrownBy(() -> tenantService.createTenant(userId, request))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> subscriptionService.activate(userId, "TESTCODE", null))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void unsubscribedBusinessIsClosedUntilItsOwnerActivatesIt() {
        AppUser owner = saveUser();
        AppUser staff = saveUser();
        Tenant tenant = tenantRepository.save(
                new Tenant("Old Salon", BusinessType.SALON, TenantStatus.ACTIVE));
        tenantMembershipRepository.save(new TenantMembership(
                tenant, owner, TenantRole.OWNER, TenantMembershipStatus.ACTIVE));
        tenantMembershipRepository.save(new TenantMembership(
                tenant, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));

        assertThat(tenantService.listWorkspaces(staff.getId()).inactiveTenantIds())
                .containsExactly(tenant.getId());
        assertThatThrownBy(() -> tenantService.getTenantContext(owner.getId(), tenant.getId()))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> subscriptionService.activate(staff.getId(), "TESTCODE", tenant.getId()))
                .isInstanceOf(AccessDeniedException.class);

        subscriptionService.activate(owner.getId(), "TESTCODE", tenant.getId());

        assertThat(tenantService.getTenantContext(staff.getId(), tenant.getId()).name())
                .isEqualTo("Old Salon");
    }

    @Test
    void staffOfOneBusinessCanStartTheirOwn() {
        AppUser staff = saveUser();
        Tenant employer = tenantRepository.save(
                new Tenant("Employer", BusinessType.SALON, TenantStatus.ACTIVE));
        tenantMembershipRepository.save(new TenantMembership(
                employer, staff, TenantRole.STAFF, TenantMembershipStatus.ACTIVE));

        subscriptionService.activate(staff.getId(), "TESTCODE", null);
        WorkspaceDto own = tenantService.createTenant(
                staff.getId(), new CreateTenantRequest("My Own", BusinessType.OTHER));

        assertThat(own.role()).isEqualTo(TenantRole.OWNER);
        assertThat(tenantService.listWorkspaces(staff.getId()).workspaces()).hasSize(2);
    }

    @Test
    void ownerDetailsAreSavedAndOnlyTheLastFourAadhaarDigitsAreKept() {
        UUID userId = saveUser().getId();
        subscriptionService.activate(userId, "TESTCODE", null);

        UUID tenantId = tenantService.createTenant(userId, new CreateTenantRequest(
                "Detailed", null, "Asha", "9876543210", "1 MG Road", "Surat", "Gujarat",
                "395003", " 24abcde1234f1z5 ", "", "123412341234")).tenantId();

        TenantProfile profile = tenantProfileRepository.findByTenantId(tenantId).orElseThrow();
        assertThat(profile.getGstNumber()).isEqualTo("24ABCDE1234F1Z5");
        assertThat(profile.getPanNumber()).isNull();
        assertThat(profile.getAadhaarLast4()).isEqualTo("1234");
    }

    private AppUser saveUser() {
        String key = UUID.randomUUID().toString();
        return appUserRepository.save(new AppUser(
                "sub-billing-" + key, key + "@businessos.io", "Billing", AppUserStatus.ACTIVE));
    }
}
