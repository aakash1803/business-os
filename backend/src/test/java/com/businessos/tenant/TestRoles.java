package com.businessos.tenant;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Gives already saved employees a role in tests. */
public final class TestRoles {

    private TestRoles() {}

    public static void grant(JdbcTemplate jdbc, Permission permission, UUID... userIds) {
        for (UUID userId : userIds) {
            jdbc.query(
                    "SELECT id, tenant_id, user_id FROM tenant_membership WHERE user_id = ? AND role = 'STAFF'",
                    row -> {
                        UUID roleId = UUID.randomUUID();
                        jdbc.update(
                                "INSERT INTO tenant_role (id, tenant_id, name, created_at, created_by, "
                                        + "updated_at, updated_by) VALUES (?, ?, ?, now(), ?, now(), ?)",
                                roleId, row.getObject("tenant_id"), "Test " + roleId, userId, userId);
                        jdbc.update(
                                "INSERT INTO tenant_role_permission (role_id, permission) VALUES (?, ?)",
                                roleId, permission.name());
                        jdbc.update(
                                "INSERT INTO membership_role (membership_id, role_id) VALUES (?, ?)",
                                row.getObject("id"), roleId);
                    },
                    userId);
        }
    }
}
