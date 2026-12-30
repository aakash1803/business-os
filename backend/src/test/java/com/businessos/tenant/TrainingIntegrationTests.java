package com.businessos.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.lead.LeadService;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Training is done in order, and required items hold back lead work. Every test rolls back. */
@SpringBootTest
@ActiveProfiles("integration")
@Transactional
class TrainingIntegrationTests {

    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantService tenantService;
    @Autowired private TenantTeamService teamService;
    @Autowired private StaffRoleService roleService;
    @Autowired private TrainingService training;
    @Autowired private LeadService leadService;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    @Test
    void requiredItemsAreDoneInOrderBeforeLeadWorkOpens() {
        AppUser owner = saveUser("owner");
        AppUser employee = saveUser("employee");
        UUID tenantId = business(owner);
        UUID sales = role(owner, tenantId, "Sales", Set.of());
        add(owner, tenantId, sales, "Watch", false);
        add(owner, tenantId, sales, "Read", true);
        join(owner, employee, tenantId, sales);

        assertThatThrownBy(() -> leadService.today(employee.getId(), tenantId))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("training");
        var steps = training.mine(employee.getId(), tenantId).steps();
        assertThat(steps).extracting(TrainingViews.Step::open).containsExactly(true, false);
        assertThatThrownBy(() -> training.markDone(
                employee.getId(), tenantId, steps.get(1).itemId()))
                .isInstanceOf(ConflictException.class);

        training.markDone(employee.getId(), tenantId, steps.get(0).itemId());
        training.markDone(employee.getId(), tenantId, steps.get(1).itemId());
        leadService.today(employee.getId(), tenantId);

        // Added later: optional only shows as pending, required closes work again.
        add(owner, tenantId, sales, "Extra", false);
        leadService.today(employee.getId(), tenantId);
        add(owner, tenantId, sales, "New rule", true);
        assertThatThrownBy(() -> leadService.today(employee.getId(), tenantId))
                .isInstanceOf(AccessDeniedException.class);

        var person = training.team(owner.getId(), tenantId).get(0);
        assertThat(person.training().done()).isEqualTo(2);
        assertThat(person.training().total()).isEqualTo(4);
        assertThat(person.training().requiredLeft()).isEqualTo(1);
    }

    @Test
    void managingNeedsPermissionAndARoleWithTrainingIsKept() {
        AppUser owner = saveUser("owner");
        AppUser trainer = saveUser("trainer");
        AppUser employee = saveUser("employee");
        UUID tenantId = business(owner);
        UUID sales = role(owner, tenantId, "Sales", Set.of());
        UUID coach = role(owner, tenantId, "Coach", Set.of(Permission.TRAINING_MANAGE));
        join(owner, trainer, tenantId, coach);
        join(owner, employee, tenantId, sales);

        assertThatThrownBy(() -> add(employee, tenantId, sales, "Mine", false))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> training.add(
                trainer.getId(), tenantId, sales, "Bad", "javascript:alert(1)", null, false))
                .isInstanceOf(BadRequestException.class);
        training.add(trainer.getId(), tenantId, sales, "Guide", null,
                new MockMultipartFile("file", "g.pdf", "application/pdf", "%PDF-1.4".getBytes()),
                false);

        var item = training.manage(trainer.getId(), tenantId).stream()
                .flatMap(list -> list.items().stream())
                .findFirst()
                .orElseThrow();
        assertThat(item.fileName()).isEqualTo("g.pdf");
        assertThat(training.file(employee.getId(), tenantId, item.itemId()).content()).isNotEmpty();
        assertThatThrownBy(() -> roleService.delete(owner.getId(), tenantId, sales))
                .isInstanceOf(ConflictException.class);

        training.remove(trainer.getId(), tenantId, item.itemId());
        entityManager.flush();
        assertThat(training.mine(employee.getId(), tenantId).total()).isZero();
    }

    private void add(AppUser by, UUID tenantId, UUID roleId, String title, boolean required) {
        training.add(by.getId(), tenantId, roleId, title, "https://youtu.be/x", null, required);
    }

    private UUID role(AppUser owner, UUID tenantId, String name, Set<Permission> permissions) {
        return roleService.save(owner.getId(), tenantId, null, name, permissions).roleId();
    }

    /** Joins without going through the Aadhaar steps, which have their own tests. */
    private void join(AppUser owner, AppUser employee, UUID tenantId, UUID roleId) {
        var invitation = teamService.createInvitation(
                owner.getId(), tenantId, employee.getEmail(), List.of(roleId));
        UUID membershipId = teamService.acceptInvitation(
                employee.getId(), employee.getEmail(), true, invitation.rawToken())
                .membershipId();
        entityManager.flush();
        entityManager.createNativeQuery(
                        "UPDATE tenant_membership SET onboarding_pending = FALSE WHERE id = :id")
                .setParameter("id", membershipId)
                .executeUpdate();
        entityManager.clear();
    }

    private UUID business(AppUser owner) {
        return tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Learn Co", BusinessType.OTHER)).tenantId();
    }

    private AppUser saveUser(String name) {
        String key = name + "-" + UUID.randomUUID();
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + key, key + "@businessos.io", name, AppUserStatus.ACTIVE));
    }
}
