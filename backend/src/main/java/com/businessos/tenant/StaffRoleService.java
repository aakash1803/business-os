package com.businessos.tenant;

import com.businessos.common.BadRequestException;
import com.businessos.common.ConflictException;
import com.businessos.common.ResourceNotFoundException;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The owner's roles. */
@Service
@Profile("!test")
public class StaffRoleService {

    private final TenantService tenantService;
    private final TenantRepository tenantRepository;
    private final StaffRoleRepository roles;

    public StaffRoleService(
            TenantService tenantService,
            TenantRepository tenantRepository,
            StaffRoleRepository roles) {
        this.tenantService = tenantService;
        this.tenantRepository = tenantRepository;
        this.roles = roles;
    }

    @Transactional(readOnly = true)
    public List<RoleView> list(UUID userId, UUID tenantId) {
        requireOwner(userId, tenantId);
        return roles.findAllByTenantIdOrderByName(tenantId).stream().map(RoleView::of).toList();
    }

    @Transactional
    public RoleView save(
            UUID userId, UUID tenantId, UUID roleId, String rawName, Set<Permission> permissions) {
        requireOwner(userId, tenantId);
        // One change at a time for a business, so two roles cannot take the same name.
        tenantRepository.findByIdAndStatusForUpdate(tenantId, TenantStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));
        String name = rawName == null ? "" : rawName.strip();
        if (name.isEmpty()) {
            throw new BadRequestException("Give the role a name");
        }
        StaffRole role = roleId == null ? new StaffRole(tenantId) : role(tenantId, roleId);
        if (!name.equalsIgnoreCase(role.getName())
                && roles.existsByTenantIdAndNameIgnoreCase(tenantId, name)) {
            throw new ConflictException("A role with this name already exists");
        }
        role.change(name, permissions == null ? EnumSet.noneOf(Permission.class) : permissions);
        return RoleView.of(roles.saveAndFlush(role));
    }

    @Transactional
    public void delete(UUID userId, UUID tenantId, UUID roleId) {
        requireOwner(userId, tenantId);
        StaffRole role = role(tenantId, roleId);
        if (roles.isHeldByAMember(roleId) || roles.isOnAnOpenInvitation(roleId)) {
            throw new ConflictException("Remove this role from employees and invitations first");
        }
        if (roles.hasTraining(roleId)) {
            throw new ConflictException("Delete the training of this role first");
        }
        roles.delete(role);
    }

    /** The roles with these ids, all of which must belong to the business. */
    Set<StaffRole> require(UUID tenantId, List<UUID> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return new LinkedHashSet<>();
        }
        Set<UUID> ids = new LinkedHashSet<>(roleIds);
        List<StaffRole> found = roles.findAllByTenantIdAndIdIn(tenantId, ids);
        if (found.size() != ids.size()) {
            throw new BadRequestException("Choose roles from this business");
        }
        return new LinkedHashSet<>(found);
    }

    private StaffRole role(UUID tenantId, UUID roleId) {
        return roles.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found"));
    }

    private void requireOwner(UUID userId, UUID tenantId) {
        tenantService.requireActiveMembershipWithRoles(userId, tenantId, EnumSet.of(TenantRole.OWNER));
    }

    public record RoleView(UUID roleId, String name, Set<Permission> permissions) {

        static RoleView of(StaffRole role) {
            return new RoleView(role.getId(), role.getName(), role.getPermissions());
        }
    }
}
