package com.businessos.tenant;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A role as named on a member or an invitation. */
public record RoleRef(UUID roleId, String name) {

    static List<RoleRef> of(Set<StaffRole> roles) {
        return roles.stream()
                .map(role -> new RoleRef(role.getId(), role.getName()))
                .sorted(Comparator.comparing(RoleRef::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
