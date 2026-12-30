package com.businessos.tenant;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** A role the owner defines, such as "Sales", with the permissions it grants. */
@Entity
@Table(name = "tenant_role")
public class StaffRole extends TenantBaseEntity {

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @ElementCollection
    @CollectionTable(name = "tenant_role_permission", joinColumns = @JoinColumn(name = "role_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "permission", nullable = false, length = 32)
    private Set<Permission> permissions = new HashSet<>();

    protected StaffRole() {}

    StaffRole(UUID tenantId) {
        setTenantId(tenantId);
    }

    void change(String newName, Set<Permission> granted) {
        name = newName;
        permissions.clear();
        permissions.addAll(granted);
    }

    public String getName() {
        return name;
    }

    public Set<Permission> getPermissions() {
        return permissions.isEmpty()
                ? EnumSet.noneOf(Permission.class)
                : EnumSet.copyOf(permissions);
    }
}
