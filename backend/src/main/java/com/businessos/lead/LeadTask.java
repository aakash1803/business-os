package com.businessos.lead;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** One piece of work on one employee's list for one day. */
@Entity
@Table(name = "lead_task")
public class LeadTask extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "lead_id", nullable = false, updatable = false)
    private UUID leadId;

    @Column(name = "membership_id", nullable = false, updatable = false)
    private UUID membershipId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 32)
    private TaskType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false, length = 32)
    private TaskKind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 32)
    private TaskState state;

    @Column(name = "due_date", nullable = false, updatable = false)
    private LocalDate dueDate;

    @Column(name = "task_id")
    private UUID taskId;

    protected LeadTask() {}

    LeadTask(UUID tenantId, UUID leadId, UUID membershipId, TaskKind kind, LocalDate dueDate) {
        this.tenantId = tenantId;
        this.leadId = leadId;
        this.membershipId = membershipId;
        this.type = TaskType.CALL;
        this.kind = kind;
        this.state = TaskState.PENDING;
        this.dueDate = dueDate;
    }

    void complete() {
        state = TaskState.DONE;
    }

    /** Left unfinished on its day, which still counts it. */
    void carry() {
        state = TaskState.CARRIED;
    }

    void move() {
        state = TaskState.MOVED;
    }

    /** Still part of that day's work for this person, as far as that day's own screens go. */
    boolean isOnList() {
        return state == TaskState.PENDING || state == TaskState.DONE;
    }

    void attachTo(UUID task) {
        taskId = task;
    }

    public UUID getTaskId() {
        return taskId;
    }

    public UUID getLeadId() {
        return leadId;
    }

    public UUID getMembershipId() {
        return membershipId;
    }

    public TaskKind getKind() {
        return kind;
    }

    public TaskState getState() {
        return state;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }
}
