package com.businessos.task;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;

/** What happened to a task. Rows are only ever added. */
@Entity
@Table(name = "task_history")
public class TaskEvent extends TenantBaseEntity {

    @Column(name = "task_id", nullable = false, updatable = false)
    private UUID taskId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 32)
    private TaskEventType type;

    @Column(name = "text", updatable = false, length = 2000)
    private String text;

    protected TaskEvent() {}

    TaskEvent(UUID tenantId, UUID taskId, TaskEventType type, String text) {
        setTenantId(tenantId);
        this.taskId = taskId;
        this.type = type;
        this.text = text;
    }

    public UUID getTaskId() {
        return taskId;
    }

    public TaskEventType getType() {
        return type;
    }

    public String getText() {
        return text;
    }
}
