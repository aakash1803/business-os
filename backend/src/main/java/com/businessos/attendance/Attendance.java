package com.businessos.attendance;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One stretch of work, from check-in to check-out. A day can have several. */
@Entity
@Table(name = "attendance")
public class Attendance extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "membership_id", nullable = false, updatable = false)
    private UUID membershipId;

    @Column(name = "work_date", nullable = false, updatable = false)
    private LocalDate workDate;

    @Column(name = "check_in_at", nullable = false, updatable = false)
    private Instant checkInAt;

    @Column(name = "check_out_at")
    private Instant checkOutAt;

    protected Attendance() {}

    Attendance(UUID tenantId, UUID membershipId, LocalDate workDate, Instant checkInAt) {
        this.tenantId = tenantId;
        this.membershipId = membershipId;
        this.workDate = workDate;
        this.checkInAt = checkInAt;
    }

    void checkOut(Instant at) {
        checkOutAt = at;
    }

    public UUID getMembershipId() {
        return membershipId;
    }

    public LocalDate getWorkDate() {
        return workDate;
    }

    public Instant getCheckInAt() {
        return checkInAt;
    }

    public Instant getCheckOutAt() {
        return checkOutAt;
    }
}
