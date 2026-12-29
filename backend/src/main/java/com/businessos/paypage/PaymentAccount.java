package com.businessos.paypage;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "payment_account")
public class PaymentAccount extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "label", nullable = false)
    private String label;

    @Column(name = "payee_name", nullable = false)
    private String payeeName;

    @Column(name = "upi_id", nullable = false)
    private String upiId;

    protected PaymentAccount() {}

    PaymentAccount(UUID tenantId) {
        this.tenantId = tenantId;
    }

    void change(String label, String payeeName, String upiId) {
        this.label = label;
        this.payeeName = payeeName;
        this.upiId = upiId;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getLabel() {
        return label;
    }

    public String getPayeeName() {
        return payeeName;
    }

    public String getUpiId() {
        return upiId;
    }
}
