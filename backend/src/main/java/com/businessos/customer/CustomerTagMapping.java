package com.businessos.customer;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;
import java.util.UUID;

/**
 * Tenant-scoped association linking a {@link Customer} and a {@link CustomerTag}.
 */
@Entity
@Table(
        name = "customer_tag_mapping",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_customer_tag_mapping_tenant_customer_tag",
                    columnNames = {"tenant_id", "customer_id", "tag_id"})
        })
public class CustomerTagMapping extends TenantBaseEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "customer_id",
            referencedColumnName = "id",
            insertable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_customer_tag_mapping_customer"))
    private Customer customer;

    @Column(name = "tag_id", nullable = false, updatable = false)
    private UUID tagId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "tag_id",
            referencedColumnName = "id",
            insertable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_customer_tag_mapping_tag"))
    private CustomerTag tag;

    protected CustomerTagMapping() {}

    public CustomerTagMapping(Customer customer, CustomerTag tag) {
        Objects.requireNonNull(customer, "customer must not be null");
        Objects.requireNonNull(tag, "tag must not be null");
        UUID customerTenantId = Objects.requireNonNull(
                customer.getTenantId(), "customer.tenantId must not be null");
        UUID tagTenantId = Objects.requireNonNull(
                tag.getTenantId(), "tag.tenantId must not be null");
        if (!customerTenantId.equals(tagTenantId)) {
            throw new IllegalArgumentException("Customer and tag must belong to the same tenant");
        }
        UUID resolvedCustomerId = Objects.requireNonNull(
                customer.getId(), "customer.id must not be null");
        UUID resolvedTagId = Objects.requireNonNull(
                tag.getId(), "tag.id must not be null");

        setTenantId(customerTenantId);
        this.customerId = resolvedCustomerId;
        this.customer = customer;
        this.tagId = resolvedTagId;
        this.tag = tag;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public Customer getCustomer() {
        return customer;
    }

    public UUID getTagId() {
        return tagId;
    }

    public CustomerTag getTag() {
        return tag;
    }
}
