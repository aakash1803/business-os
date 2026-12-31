package com.businessos.task;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One piece of work for one employee on one day. */
@Entity
@Table(name = "task")
public class Task extends TenantBaseEntity {

    @Column(name = "membership_id", nullable = false, updatable = false)
    private UUID membershipId;

    @Column(name = "task_type_id", updatable = false)
    private UUID templateId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false, length = 32)
    private WorkKind kind;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "details", length = 2000)
    private String details;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "fields", nullable = false)
    private List<TaskSpec.FieldValue> fields;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "actions", nullable = false, updatable = false)
    private List<TaskSpec.Action> actions;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "position", nullable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private TaskStatus status;

    /** A delivery step of a sale; it is not repeated by copying a day. */
    @Column(name = "job_work", nullable = false)
    private boolean jobWork;

    @Column(name = "incentive_amount", precision = 12, scale = 2)
    private BigDecimal incentive;

    /** Null until the owner approves or declines it. */
    @Enumerated(EnumType.STRING)
    @Column(name = "incentive_state", length = 32)
    private IncentiveState incentiveState;

    protected Task() {}

    Task(
            UUID tenantId,
            UUID membershipId,
            UUID templateId,
            WorkKind kind,
            String title,
            String details,
            List<TaskSpec.FieldValue> fields,
            List<TaskSpec.Action> actions,
            LocalDate dueDate,
            int position) {
        setTenantId(tenantId);
        this.membershipId = membershipId;
        this.templateId = templateId;
        this.kind = kind;
        this.title = title;
        this.details = details;
        this.fields = fields;
        this.actions = actions;
        this.dueDate = dueDate;
        this.position = position;
        this.status = TaskStatus.PENDING;
    }

    void change(String newTitle, String newDetails, List<TaskSpec.FieldValue> newFields) {
        title = newTitle;
        details = newDetails;
        fields = newFields;
    }

    void offer(BigDecimal amount) {
        incentive = amount;
    }

    void decide(IncentiveState state) {
        incentiveState = state;
    }

    public BigDecimal getIncentive() {
        return incentive;
    }

    public IncentiveState getIncentiveState() {
        return incentiveState;
    }

    void markJobWork() {
        jobWork = true;
    }

    boolean isJobWork() {
        return jobWork;
    }

    void setStatus(TaskStatus newStatus) {
        status = newStatus;
    }

    void moveTo(int newPosition) {
        position = newPosition;
    }

    void reschedule(LocalDate date, int newPosition) {
        dueDate = date;
        position = newPosition;
    }

    public UUID getMembershipId() {
        return membershipId;
    }

    public UUID getTemplateId() {
        return templateId;
    }

    public WorkKind getKind() {
        return kind;
    }

    public String getTitle() {
        return title;
    }

    public String getDetails() {
        return details;
    }

    public List<TaskSpec.FieldValue> getFields() {
        return fields;
    }

    public List<TaskSpec.Action> getActions() {
        return actions;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public int getPosition() {
        return position;
    }

    public TaskStatus getStatus() {
        return status;
    }
}
