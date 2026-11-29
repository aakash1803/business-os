package com.businessos.customer;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Objects;
import java.util.UUID;

/**
 * Tenant-scoped note attached to a {@link Customer}.
 */
@Entity
@Table(name = "customer_note")
public class CustomerNote extends TenantBaseEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "customer_id",
            referencedColumnName = "id",
            insertable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_customer_note_customer"))
    private Customer customer;

    @Column(name = "content", nullable = false, length = 2000)
    private String content;

    protected CustomerNote() {}

    public CustomerNote(Customer customer, String content) {
        Objects.requireNonNull(customer, "customer must not be null");
        UUID resolvedTenantId = Objects.requireNonNull(
                customer.getTenantId(), "customer.tenantId must not be null");
        UUID resolvedCustomerId = Objects.requireNonNull(
                customer.getId(), "customer.id must not be null");
        setTenantId(resolvedTenantId);
        this.customerId = resolvedCustomerId;
        this.customer = customer;
        this.content = content;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public Customer getCustomer() {
        return customer;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}
