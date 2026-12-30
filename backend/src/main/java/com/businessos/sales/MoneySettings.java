package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "money_settings")
public class MoneySettings extends TenantBaseEntity {

    /** Prices include GST at this rate. Zero for a business not registered. */
    static final BigDecimal DEFAULT_GST = new BigDecimal("18");

    @Column(name = "gst_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal gstPercent;

    protected MoneySettings() {}

    MoneySettings(UUID tenantId) {
        setTenantId(tenantId);
        gstPercent = DEFAULT_GST;
    }

    void setGstPercent(BigDecimal percent) {
        gstPercent = percent;
    }

    public BigDecimal getGstPercent() {
        return gstPercent;
    }
}
