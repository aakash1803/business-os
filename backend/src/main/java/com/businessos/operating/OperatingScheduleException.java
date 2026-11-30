package com.businessos.operating;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Date-specific tenant operating schedule override representing either closure or modified hours.
 */
@Entity
@Table(
        name = "operating_schedule_exception",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_operating_exception_tenant_date",
                    columnNames = {"tenant_id", "exception_date"}),
            @UniqueConstraint(
                    name = "uk_operating_exception_tenant_id_id",
                    columnNames = {"tenant_id", "id"})
        })
public class OperatingScheduleException extends TenantBaseEntity {

    @Column(name = "exception_date", nullable = false)
    private LocalDate exceptionDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "exception_type", nullable = false, length = 32)
    private OperatingExceptionType exceptionType;

    @Column(name = "reason", length = 255)
    private String reason;

    protected OperatingScheduleException() {}

    public OperatingScheduleException(
            UUID tenantId,
            LocalDate exceptionDate,
            OperatingExceptionType exceptionType,
            String reason) {
        setTenantId(Objects.requireNonNull(tenantId, "tenantId must not be null"));
        this.exceptionDate = Objects.requireNonNull(
                exceptionDate, "exceptionDate must not be null");
        this.exceptionType = Objects.requireNonNull(
                exceptionType, "exceptionType must not be null");
        this.reason = reason;
    }

    public LocalDate getExceptionDate() {
        return exceptionDate;
    }

    public void setExceptionDate(LocalDate exceptionDate) {
        this.exceptionDate = exceptionDate;
    }

    public OperatingExceptionType getExceptionType() {
        return exceptionType;
    }

    public void setExceptionType(OperatingExceptionType exceptionType) {
        this.exceptionType = exceptionType;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
