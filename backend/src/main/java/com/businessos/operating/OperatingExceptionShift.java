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
 * Same-day wall-clock operating shift window belonging to an {@link OperatingScheduleException}.
 */
@Entity
@Table(
        name = "operating_exception_shift",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_operating_exception_shift_index",
                    columnNames = {"tenant_id", "exception_id", "shift_index"})
        })
public class OperatingExceptionShift extends TenantBaseEntity {

    @Column(name = "exception_id", nullable = false, updatable = false)
    private UUID exceptionId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "exception_id",
            referencedColumnName = "id",
            insertable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_operating_exception_shift_exception"))
    private OperatingScheduleException exception;

    @Column(name = "shift_index", nullable = false)
    private int shiftIndex;

    @Column(name = "label", length = 64)
    private String label;

    @Column(name = "open_time", nullable = false)
    private LocalTime openTime;

    @Column(name = "close_time", nullable = false)
    private LocalTime closeTime;

    protected OperatingExceptionShift() {}

    public OperatingExceptionShift(
            OperatingScheduleException exception,
            int shiftIndex,
            String label,
            LocalTime openTime,
            LocalTime closeTime) {
        Objects.requireNonNull(exception, "exception must not be null");
        UUID resolvedTenantId = Objects.requireNonNull(
                exception.getTenantId(), "exception.tenantId must not be null");
        UUID resolvedExceptionId = Objects.requireNonNull(
                exception.getId(), "exception.id must not be null");
        setTenantId(resolvedTenantId);
        this.exceptionId = resolvedExceptionId;
        this.exception = exception;
        this.shiftIndex = shiftIndex;
        this.label = label;
        this.openTime = Objects.requireNonNull(openTime, "openTime must not be null");
        this.closeTime = Objects.requireNonNull(closeTime, "closeTime must not be null");
    }

    public UUID getExceptionId() {
        return exceptionId;
    }

    public OperatingScheduleException getException() {
        return exception;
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
