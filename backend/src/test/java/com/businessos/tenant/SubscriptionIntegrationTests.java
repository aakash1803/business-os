package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Runs with the subscription rule on. Every test rolls back, so no data is left or removed. */
@SpringBootTest(properties = "app.billing.required=true")
@ActiveProfiles("integration")
@EnabledIf("isLocalPostgresAvailable")
@Transactional
class SubscriptionIntegrationTests {

    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private TenantMembershipRepository tenantMembershipRepository;
    @Autowired private TenantService tenantService;
    @Autowired private SubscriptionService subscriptionService;

    static boolean isLocalPostgresAvailable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", 5433), 500);
            return true;
        } catch (IOException ex) {
            return false;
        }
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

        subscriptionService.activate(userId, "  devtriq18 ", null);
        UUID tenantId = tenantService.createTenant(userId, request).tenantId();

        assertThat(tenantService.getTenantContext(userId, tenantId).name()).isEqualTo("Paid Salon");
        assertThat(tenantService.listWorkspaces(userId).inactiveTenantIds()).isEmpty();
        assertThatThrownBy(() -> tenantService.createTenant(userId, request))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> subscriptionService.activate(userId, "DEVTRIQ18", null))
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
        assertThatThrownBy(() -> subscriptionService.activate(staff.getId(), "DEVTRIQ18", tenant.getId()))
                .isInstanceOf(AccessDeniedException.class);

        subscriptionService.activate(owner.getId(), "DEVTRIQ18", tenant.getId());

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

        subscriptionService.activate(staff.getId(), "DEVTRIQ18", null);
        WorkspaceDto own = tenantService.createTenant(
                staff.getId(), new CreateTenantRequest("My Own", BusinessType.OTHER));

        assertThat(own.role()).isEqualTo(TenantRole.OWNER);
        assertThat(tenantService.listWorkspaces(staff.getId()).workspaces()).hasSize(2);
    }

    private AppUser saveUser() {
        String key = UUID.randomUUID().toString();
        return appUserRepository.save(new AppUser(
                "sub-billing-" + key, key + "@businessos.io", "Billing", AppUserStatus.ACTIVE));
    }
}
