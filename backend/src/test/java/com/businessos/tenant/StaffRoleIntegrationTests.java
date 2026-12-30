package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Roles decide what an employee may do. Every test rolls back. */
@SpringBootTest
@ActiveProfiles("integration")
@Transactional
class StaffRoleIntegrationTests {

    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantService tenantService;
    @Autowired private TenantTeamService teamService;
    @Autowired private StaffRoleService roleService;

    @Test
    void anInvitedEmployeeGetsExactlyWhatTheirRolesAllow() {
        AppUser owner = saveUser("owner");
        AppUser employee = saveUser("employee");
        UUID tenantId = business(owner);
        UUID sales = roleService.save(owner.getId(), tenantId, null, "Sales",
                Set.of(Permission.LEADS_MANAGE)).roleId();
        UUID books = roleService.save(owner.getId(), tenantId, null, "Books",
                Set.of(Permission.REVENUE_VIEW)).roleId();

        var invitation = teamService.createInvitation(
                owner.getId(), tenantId, employee.getEmail(), List.of(sales, books));
        assertThat(invitation.roles()).extracting(RoleRef::name).containsExactly("Books", "Sales");
        var accepted = teamService.acceptInvitation(
                employee.getId(), employee.getEmail(), true, invitation.rawToken());

        // Managing leads includes seeing them.
        assertThat(accepted.workspace().permissions()).containsExactlyInAnyOrder(
                Permission.LEADS_MANAGE, Permission.LEADS_VIEW_ALL, Permission.REVENUE_VIEW);

        teamService.updateMemberRoles(owner.getId(), tenantId, accepted.membershipId(), List.of());
        assertThat(roleService.list(owner.getId(), tenantId)).hasSize(2);
        assertThatThrownBy(() -> roleService.list(employee.getId(), tenantId))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void roleNamesAreUniqueAndARoleInUseCannotBeDeleted() {
        AppUser owner = saveUser("owner");
        AppUser other = saveUser("other");
        UUID tenantId = business(owner);
        UUID sales = roleService.save(owner.getId(), tenantId, null, "Sales", Set.of()).roleId();

        assertThatThrownBy(() -> roleService.save(owner.getId(), tenantId, null, " sales ", Set.of()))
                .isInstanceOf(ConflictException.class);
        // A role from another business cannot be given out.
        UUID foreign = roleService.save(other.getId(), business(other), null, "Sales", Set.of()).roleId();
        assertThatThrownBy(() -> teamService.createInvitation(
                owner.getId(), tenantId, "a@example.com", List.of(foreign)))
                .isInstanceOf(BadRequestException.class);

        teamService.createInvitation(owner.getId(), tenantId, "b@example.com", List.of(sales));
        assertThatThrownBy(() -> roleService.delete(owner.getId(), tenantId, sales))
                .isInstanceOf(ConflictException.class);
    }

    private UUID business(AppUser owner) {
        return tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Role Co", BusinessType.OTHER)).tenantId();
    }

    private AppUser saveUser(String name) {
        String key = name + "-" + UUID.randomUUID();
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + key, key + "@businessos.io", name, AppUserStatus.ACTIVE));
    }
}
