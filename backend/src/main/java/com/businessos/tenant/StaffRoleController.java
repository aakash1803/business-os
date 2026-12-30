package com.businessos.tenant;

import com.businessos.auth.AuthenticatedUserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!test")
@RequestMapping("/api/tenants/{tenantId}/roles")
public class StaffRoleController {

    private final StaffRoleService service;

    public StaffRoleController(StaffRoleService service) {
        this.service = service;
    }

    public record RoleRequest(
            @NotBlank(message = "Give the role a name") @Size(max = 60) String name,
            Set<Permission> permissions) {}

    @GetMapping
    public List<StaffRoleService.RoleView> list(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId) {
        return service.list(AuthenticatedUserPrincipal.requireUserId(principal), tenantId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StaffRoleService.RoleView create(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @Valid @RequestBody RoleRequest request) {
        return service.save(AuthenticatedUserPrincipal.requireUserId(principal),
                tenantId, null, request.name(), request.permissions());
    }

    @PutMapping("/{roleId}")
    public StaffRoleService.RoleView update(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID roleId,
            @Valid @RequestBody RoleRequest request) {
        return service.save(AuthenticatedUserPrincipal.requireUserId(principal),
                tenantId, roleId, request.name(), request.permissions());
    }

    @DeleteMapping("/{roleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID tenantId,
            @PathVariable UUID roleId) {
        service.delete(AuthenticatedUserPrincipal.requireUserId(principal), tenantId, roleId);
    }
}
