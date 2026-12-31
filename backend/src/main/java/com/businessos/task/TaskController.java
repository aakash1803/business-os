package com.businessos.task;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}")
public class TaskController {

    private final TaskService service;

    public TaskController(TaskService service) {
        this.service = service;
    }

    public record TemplateRequest(
            String title,
            @NotNull WorkKind kind,
            @NotNull List<TaskSpec.Field> fields,
            @NotNull List<TaskSpec.Action> actions,
            BigDecimal incentive) {}

    /** From a template, or a one-off with its own title and kind. */
    public record NewTask(
            @NotNull UUID membershipId,
            @NotNull LocalDate date,
            UUID templateId,
            WorkKind kind,
            String title,
            String details,
            List<String> values,
            Integer fromPool,
            String numbers,
            BigDecimal incentive) {}

    public record OrderRequest(@NotNull List<UUID> templateIds) {}

    public record TaskChange(
            String title, String details, List<String> values, BigDecimal incentive) {}

    public record TaskOrder(
            @NotNull UUID membershipId, @NotNull LocalDate date, @NotNull List<UUID> taskIds) {}

    public record DateRequest(@NotNull LocalDate date) {}

    public record CopyRequest(@NotNull UUID membershipId, @NotNull LocalDate date) {}

    public record DoneRequest(@NotNull Boolean done) {}

    public record TextRequest(String text) {}

    public record Copied(int copied) {}

    @GetMapping("/task-types")
    public List<TaskViews.Template> templates(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.templates(userId(principal), tenantId);
    }

    @PostMapping("/task-types")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addTemplate(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody TemplateRequest request) {
        service.saveTemplate(userId(principal), tenantId, null,
                request.title(), request.kind(), request.fields(), request.actions(),
                request.incentive());
    }

    @PutMapping("/task-types/{templateId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeTemplate(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID templateId,
            @Valid @RequestBody TemplateRequest request) {
        service.saveTemplate(userId(principal), tenantId, templateId,
                request.title(), request.kind(), request.fields(), request.actions(),
                request.incentive());
    }

    @PutMapping("/task-types/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reorderTemplates(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody OrderRequest request) {
        service.reorderTemplates(userId(principal), tenantId, request.templateIds());
    }

    @DeleteMapping("/task-types/{templateId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTemplate(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID templateId) {
        service.deleteTemplate(userId(principal), tenantId, templateId);
    }

    @GetMapping("/tasks/employees")
    public List<TaskViews.Employee> employees(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.employees(userId(principal), tenantId);
    }

    @GetMapping("/tasks/team")
    public List<TaskViews.MemberDay> team(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return service.team(userId(principal), tenantId, date);
    }

    @GetMapping("/tasks")
    public TaskViews.Day forEmployee(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam UUID membershipId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return service.forEmployee(userId(principal), tenantId, membershipId, date);
    }

    @PostMapping("/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskViews.Created create(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody NewTask request) {
        return service.create(userId(principal), tenantId, request);
    }

    @PostMapping("/tasks/copy")
    public Copied copy(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody CopyRequest request) {
        return new Copied(service.copyPrevious(
                userId(principal), tenantId, request.membershipId(), request.date()));
    }

    @PutMapping("/tasks/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reorder(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody TaskOrder request) {
        service.reorder(userId(principal), tenantId,
                request.membershipId(), request.date(), request.taskIds());
    }

    @PutMapping("/tasks/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID taskId,
            @RequestBody TaskChange request) {
        service.change(userId(principal), tenantId, taskId, request);
    }

    @DeleteMapping("/tasks/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID taskId) {
        service.delete(userId(principal), tenantId, taskId);
    }

    @PutMapping("/tasks/{taskId}/date")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reschedule(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID taskId,
            @Valid @RequestBody DateRequest request) {
        service.reschedule(userId(principal), tenantId, taskId, request.date());
    }

    @PostMapping("/tasks/{taskId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID taskId) {
        service.cancel(userId(principal), tenantId, taskId);
    }

    @GetMapping("/tasks/mine")
    public TaskViews.Day mine(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date) {
        return service.mine(userId(principal), tenantId, date);
    }

    @PutMapping("/tasks/{taskId}/done")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void done(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID taskId,
            @Valid @RequestBody DoneRequest request) {
        service.setDone(userId(principal), tenantId, taskId, request.done());
    }

    @PostMapping("/tasks/{taskId}/notes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void note(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID taskId,
            @RequestBody TextRequest request) {
        service.addNote(userId(principal), tenantId, taskId, request.text());
    }

    @PostMapping("/tasks/{taskId}/actions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void action(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID taskId,
            @RequestBody TextRequest request) {
        service.logAction(userId(principal), tenantId, taskId, request.text());
    }

    private static UUID userId(AuthenticatedUserPrincipal principal) {
        return AuthenticatedUserPrincipal.requireUserId(principal);
    }
}
