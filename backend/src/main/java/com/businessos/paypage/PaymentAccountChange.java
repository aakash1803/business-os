package com.businessos.paypage;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "payment_account_change")
public class PaymentAccountChange extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "description", nullable = false, updatable = false, length = 1000)
    private String description;

    protected PaymentAccountChange() {}

    PaymentAccountChange(UUID tenantId, String description) {
        this.tenantId = tenantId;
        this.description = description;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getDescription() {
        return description;
    }
}
