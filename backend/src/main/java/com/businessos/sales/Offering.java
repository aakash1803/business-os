package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import com.businessos.lead.SaleTerms;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A service the business sells, with the steps that deliver it. */
@Entity
@Table(name = "service")
public class Offering extends TenantBaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "steps", nullable = false)
    private List<SaleTerms.Step> steps;

    protected Offering() {}

    Offering(UUID tenantId) {
        setTenantId(tenantId);
    }

    void change(String newName, List<SaleTerms.Step> newSteps) {
        name = newName;
        steps = newSteps;
    }

    public String getName() {
        return name;
    }

    public List<SaleTerms.Step> getSteps() {
        return steps;
    }
}
