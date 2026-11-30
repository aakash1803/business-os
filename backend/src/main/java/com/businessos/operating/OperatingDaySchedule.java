package com.businessos.operating;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.DayOfWeek;
import java.util.Objects;
import java.util.UUID;

/**
 * Tenant-scoped weekly operating schedule configuration for a single day of the week.
 */
@Entity
@Table(
        name = "operating_day_schedule",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_operating_day_schedule_tenant_day",
                    columnNames = {"tenant_id", "day_of_week"}),
            @UniqueConstraint(
                    name = "uk_operating_day_schedule_tenant_id_id",
                    columnNames = {"tenant_id", "id"})
        })
public class OperatingDaySchedule extends TenantBaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false, length = 16)
    private DayOfWeek dayOfWeek;

    @Column(name = "is_working_day", nullable = false)
    private boolean isWorkingDay;

    protected OperatingDaySchedule() {}

    public OperatingDaySchedule(UUID tenantId, DayOfWeek dayOfWeek, boolean isWorkingDay) {
        setTenantId(Objects.requireNonNull(tenantId, "tenantId must not be null"));
        this.dayOfWeek = Objects.requireNonNull(dayOfWeek, "dayOfWeek must not be null");
        this.isWorkingDay = isWorkingDay;
    }

    public DayOfWeek getDayOfWeek() {
        return dayOfWeek;
    }

    public boolean isWorkingDay() {
        return isWorkingDay;
    }

    public void setWorkingDay(boolean workingDay) {
        isWorkingDay = workingDay;
    }
}
