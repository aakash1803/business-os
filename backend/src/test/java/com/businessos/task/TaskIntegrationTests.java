package com.businessos.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import com.businessos.lead.CallOutcome;
import com.businessos.lead.LeadService;
import com.businessos.lead.RecordCallRequest;
import com.businessos.tenant.BusinessType;
import com.businessos.tenant.CreateTenantRequest;
import com.businessos.tenant.TenantService;
import com.businessos.tenant.TenantTeamService;
import com.businessos.user.AppUser;
import com.businessos.user.AppUserRepository;
import com.businessos.user.AppUserStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** A working day: given out, done, and kept apart from other people's. Every test rolls back. */
@SpringBootTest
@ActiveProfiles("integration")
@Transactional
class TaskIntegrationTests {

    @Autowired private AppUserRepository appUserRepository;
    @Autowired private TenantService tenantService;
    @Autowired private TenantTeamService teamService;
    @Autowired private TaskService service;
    @Autowired private LeadService leadService;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    @Test
    void taskTypesKeepTheOrderTheOwnerGivesThem() {
        AppUser owner = saveUser("owner");
        UUID tenantId = business(owner);
        for (String title : List.of("Second", "First")) {
            service.saveTemplate(owner.getId(), tenantId, null, title, WorkKind.GENERAL,
                    List.of(), List.of(), null);
        }
        // A new one goes at the end, not into alphabetical order.
        var ids = service.templates(owner.getId(), tenantId).stream()
                .map(TaskViews.Template::id)
                .toList();
        assertThat(service.templates(owner.getId(), tenantId))
                .extracting(TaskViews.Template::title)
                .containsExactly("Second", "First");

        service.reorderTemplates(owner.getId(), tenantId, List.of(ids.get(1), ids.get(0)));
        assertThat(service.templates(owner.getId(), tenantId))
                .extracting(TaskViews.Template::title)
                .containsExactly("First", "Second");
        assertThatThrownBy(() -> service.reorderTemplates(
                owner.getId(), tenantId, List.of(ids.get(0))))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void aWorkingDayIsAssignedAndCompleted() {
        AppUser owner = saveUser("owner");
        AppUser employee = saveUser("employee");
        AppUser other = saveUser("other");
        UUID tenantId = business(owner);
        UUID member = join(owner, employee, tenantId);
        join(owner, other, tenantId);
        LocalDate today = service.forEmployee(owner.getId(), tenantId, member, null).today();

        service.saveTemplate(owner.getId(), tenantId, null, "Post an advert", WorkKind.GENERAL,
                List.of(new TaskSpec.Field("Page link", TaskSpec.FieldKind.LINK, true)),
                List.of(new TaskSpec.Action("Posted", TaskSpec.Behaviour.LOG)), null);
        UUID template = service.templates(owner.getId(), tenantId).get(0).id();
        assertThatThrownBy(() -> service.create(owner.getId(), tenantId,
                task(member, today, template, List.of("not a link"), null, null)))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.templates(employee.getId(), tenantId))
                .isInstanceOf(AccessDeniedException.class);

        UUID advert = service.create(owner.getId(), tenantId,
                task(member, today, template, List.of("https://example.com/page"), null, null))
                .taskId();
        var calls = service.create(owner.getId(), tenantId,
                task(member, today, null, null, 0, "9876500001\n9876500002\nnonsense"));
        assertThat(calls.added()).isEqualTo(2);
        assertThat(calls.skipped()).isEqualTo(1);
        service.reorder(owner.getId(), tenantId, member, today, List.of(calls.taskId(), advert));
        service.change(owner.getId(), tenantId, advert, new TaskController.TaskChange(
                "Post the new advert", "Before noon", List.of("https://example.com/new"), null));
        UUID extra = service.create(owner.getId(), tenantId,
                task(member, today, null, List.of(), 0, "9876500009")).taskId();
        service.delete(owner.getId(), tenantId, extra);
        entityManager.flush();

        var mine = service.mine(employee.getId(), tenantId, null).tasks();
        assertThat(mine).extracting(TaskViews.View::id).containsExactly(calls.taskId(), advert);
        assertThat(mine.get(0).total()).isEqualTo(2);
        assertThatThrownBy(() -> service.setDone(other.getId(), tenantId, advert, true))
                .isInstanceOf(ResourceNotFoundException.class);

        service.logAction(employee.getId(), tenantId, advert, "Posted");
        service.addNote(employee.getId(), tenantId, advert, "Done on the main page");
        service.setDone(employee.getId(), tenantId, advert, true);
        var list = leadService.today(employee.getId(), tenantId);
        assertThat(list.total()).isEqualTo(2);
        for (var item : list.items()) {
            leadService.recordCall(employee.getId(), tenantId, item.lead().id(),
                    new RecordCallRequest(CallOutcome.WRONG_NUMBER, null, null, null));
        }

        var done = service.mine(employee.getId(), tenantId, null).tasks();
        assertThat(done).extracting(TaskViews.View::status)
                .containsOnly(TaskStatus.DONE);
        assertThat(done.get(1).history()).extracting(TaskViews.Event::type).containsExactly(
                TaskEventType.ASSIGNED, TaskEventType.EDITED, TaskEventType.ACTION,
                TaskEventType.NOTE, TaskEventType.DONE);
        // Pressing copy twice adds nothing the second time.
        assertThat(service.copyPrevious(owner.getId(), tenantId, member, today.plusDays(1)))
                .isEqualTo(1);
        assertThat(service.copyPrevious(owner.getId(), tenantId, member, today.plusDays(1)))
                .isZero();
    }

    @Test
    void cancellingACallingTaskReturnsUncalledNumbersToThePool() {
        AppUser owner = saveUser("owner");
        AppUser employee = saveUser("employee");
        UUID tenantId = business(owner);
        UUID member = join(owner, employee, tenantId);
        LocalDate today = service.forEmployee(owner.getId(), tenantId, member, null).today();

        UUID calls = service.create(owner.getId(), tenantId,
                task(member, today, null, null, 0, "9876500003")).taskId();
        service.cancel(owner.getId(), tenantId, calls);

        assertThat(leadService.today(employee.getId(), tenantId).total()).isZero();
        // The number is in the pool again, so it can be taken from there.
        assertThat(service.create(owner.getId(), tenantId,
                task(member, today, null, null, 5, null)).added()).isEqualTo(1);
        assertThatThrownBy(() -> service.create(owner.getId(), tenantId,
                task(member, today, null, null, 5, null)))
                .isInstanceOf(ConflictException.class);
    }

    private static TaskController.NewTask task(
            UUID member,
            LocalDate date,
            UUID template,
            List<String> values,
            Integer fromPool,
            String numbers) {
        boolean calling = fromPool != null;
        return new TaskController.NewTask(
                member, date, template, calling ? WorkKind.LEAD_CALLING : null,
                calling ? "Cold calling" : null, null, values, fromPool, numbers, null);
    }

    /** Joins without going through the Aadhaar steps, which have their own tests. */
    private UUID join(AppUser owner, AppUser employee, UUID tenantId) {
        var invitation = teamService.createInvitation(
                owner.getId(), tenantId, employee.getEmail(), List.of());
        UUID membershipId = teamService.acceptInvitation(
                employee.getId(), employee.getEmail(), true, invitation.rawToken())
                .membershipId();
        entityManager.flush();
        entityManager.createNativeQuery(
                        "UPDATE tenant_membership SET onboarding_pending = FALSE WHERE id = :id")
                .setParameter("id", membershipId)
                .executeUpdate();
        entityManager.clear();
        return membershipId;
    }

    private UUID business(AppUser owner) {
        return tenantService.createTenant(
                owner.getId(), new CreateTenantRequest("Task Co", BusinessType.OTHER)).tenantId();
    }

    private AppUser saveUser(String name) {
        String key = name + "-" + UUID.randomUUID();
        return appUserRepository.saveAndFlush(new AppUser(
                "sub-" + key, key + "@businessos.io", name, AppUserStatus.ACTIVE));
    }
}
