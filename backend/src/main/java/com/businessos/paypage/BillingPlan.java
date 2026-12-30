package com.businessos.paypage;

import com.businessos.common.BaseEntity;
import com.businessos.lead.SaleTerms;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.math.BigDecimal;

@Entity
@Table(name = "billing_plan")
public class BillingPlan extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "name")
    private String name;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "features", nullable = false, length = 2000)
    private String features;

    @Column(name = "button_label")
    private String buttonLabel;

    @Column(name = "service_id")
    private UUID serviceId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "cost_lines", nullable = false)
    private List<SaleTerms.CostLine> costLines = new ArrayList<>();

    protected BillingPlan() {}

    BillingPlan(UUID tenantId) {
        this.tenantId = tenantId;
    }

    void change(String name, BigDecimal amount, String features, String buttonLabel) {
        this.name = name;
        this.amount = amount;
        this.features = features;
        this.buttonLabel = buttonLabel;
    }

    public void sellAs(UUID service, List<SaleTerms.CostLine> lines) {
        serviceId = service;
        costLines = lines;
    }

    public UUID getServiceId() {
        return serviceId;
    }

    public List<SaleTerms.CostLine> getCostLines() {
        return costLines;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getFeatures() {
        return features;
    }

    public String getButtonLabel() {
        return buttonLabel;
    }
}
