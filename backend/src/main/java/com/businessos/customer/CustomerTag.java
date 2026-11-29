package com.businessos.customer;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;

/**
 * Tenant-scoped reusable classification tag for organizing customers.
 */
@Entity
@Table(
        name = "customer_tag",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_customer_tag_tenant_id_id",
                    columnNames = {"tenant_id", "id"})
        })
public class CustomerTag extends TenantBaseEntity {

    @Column(name = "name", nullable = false, length = 64)
    private String name;

    @Column(name = "color", length = 7)
    private String color;

    protected CustomerTag() {}

    public CustomerTag(UUID tenantId, String name, String color) {
        setTenantId(tenantId);
        this.name = name;
        this.color = color;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }
}
