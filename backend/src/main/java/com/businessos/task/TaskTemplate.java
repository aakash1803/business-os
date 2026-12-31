package com.businessos.task;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A kind of work the owner gives out again and again. */
@Entity
@Table(name = "task_type")
public class TaskTemplate extends TenantBaseEntity {

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false, length = 32)
    private WorkKind kind;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "fields", nullable = false)
    private List<TaskSpec.Field> fields;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "actions", nullable = false)
    private List<TaskSpec.Action> actions;

    /** Paid for completing such a task, once approved. Null for none. */
    @Column(name = "incentive_amount", precision = 12, scale = 2)
    private BigDecimal incentive;

    /** Where the owner put it in the list. */
    @Column(name = "position", nullable = false)
    private int position;

    protected TaskTemplate() {}

    TaskTemplate(UUID tenantId, WorkKind kind) {
        setTenantId(tenantId);
        this.kind = kind;
    }

    void change(String newTitle, List<TaskSpec.Field> newFields, List<TaskSpec.Action> newActions) {
        title = newTitle;
        fields = newFields;
        actions = newActions;
    }

    void setIncentive(BigDecimal amount) {
        incentive = amount;
    }

    void moveTo(int newPosition) {
        position = newPosition;
    }

    public int getPosition() {
        return position;
    }

    public BigDecimal getIncentive() {
        return incentive;
    }

    public String getTitle() {
        return title;
    }

    public WorkKind getKind() {
        return kind;
    }

    public List<TaskSpec.Field> getFields() {
        return fields;
    }

    public List<TaskSpec.Action> getActions() {
        return actions;
    }
}
