package com.businessos.operating;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalTime;
import java.util.Objects;
import java.util.UUID;

/**
 * Same-day wall-clock operating shift window belonging to an {@link OperatingDaySchedule}.
 */
@Entity
@Table(
        name = "operating_shift",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_operating_shift_day_index",
                    columnNames = {"tenant_id", "day_schedule_id", "shift_index"})
        })
public class OperatingShift extends TenantBaseEntity {

    @Column(name = "day_schedule_id", nullable = false, updatable = false)
    private UUID dayScheduleId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "day_schedule_id",
            referencedColumnName = "id",
            insertable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_operating_shift_day_schedule"))
    private OperatingDaySchedule daySchedule;

    @Column(name = "shift_index", nullable = false)
    private int shiftIndex;

    @Column(name = "label", length = 64)
    private String label;

    @Column(name = "open_time", nullable = false)
    private LocalTime openTime;

    @Column(name = "close_time", nullable = false)
    private LocalTime closeTime;

    protected OperatingShift() {}

    public OperatingShift(
            OperatingDaySchedule daySchedule,
            int shiftIndex,
            String label,
            LocalTime openTime,
            LocalTime closeTime) {
        Objects.requireNonNull(daySchedule, "daySchedule must not be null");
        UUID resolvedTenantId = Objects.requireNonNull(
                daySchedule.getTenantId(), "daySchedule.tenantId must not be null");
        UUID resolvedDayScheduleId = Objects.requireNonNull(
                daySchedule.getId(), "daySchedule.id must not be null");
        setTenantId(resolvedTenantId);
        this.dayScheduleId = resolvedDayScheduleId;
        this.daySchedule = daySchedule;
        this.shiftIndex = shiftIndex;
        this.label = label;
        this.openTime = Objects.requireNonNull(openTime, "openTime must not be null");
        this.closeTime = Objects.requireNonNull(closeTime, "closeTime must not be null");
    }

    public UUID getDayScheduleId() {
        return dayScheduleId;
    }

    public OperatingDaySchedule getDaySchedule() {
        return daySchedule;
    }

    public int getShiftIndex() {
        return shiftIndex;
    }

    public void setShiftIndex(int shiftIndex) {
        this.shiftIndex = shiftIndex;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public LocalTime getOpenTime() {
        return openTime;
    }

    public void setOpenTime(LocalTime openTime) {
        this.openTime = openTime;
    }

    public LocalTime getCloseTime() {
        return closeTime;
    }

    public void setCloseTime(LocalTime closeTime) {
        this.closeTime = closeTime;
    }
}
