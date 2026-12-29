package com.businessos.lead;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "lead_settings")
public class LeadSettings extends BaseEntity {

    static final int DEFAULT_DAILY_LIMIT = 80;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "default_daily_limit", nullable = false)
    private int defaultDailyLimit;

    @Column(name = "last_noon_run")
    private LocalDate lastNoonRun;

    protected LeadSettings() {}

    LeadSettings(UUID tenantId) {
        this.tenantId = tenantId;
        this.defaultDailyLimit = DEFAULT_DAILY_LIMIT;
    }

    public int getDefaultDailyLimit() {
        return defaultDailyLimit;
    }

    void setDefaultDailyLimit(int limit) {
        defaultDailyLimit = limit;
    }

    public LocalDate getLastNoonRun() {
        return lastNoonRun;
    }

    void markNoonRun(LocalDate date) {
        lastNoonRun = date;
    }
}
