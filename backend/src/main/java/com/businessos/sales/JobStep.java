package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "job_step")
public class JobStep extends TenantBaseEntity {

    @Column(name = "job_id", nullable = false, updatable = false)
    private UUID jobId;

    @Column(name = "position", nullable = false, updatable = false)
    private int position;

    @Column(name = "title", nullable = false, updatable = false, length = 100)
    private String title;

    @Column(name = "details", updatable = false, length = 1000)
    private String details;

    /** The task it was last given out as. */
    @Column(name = "task_id")
    private UUID taskId;

    protected JobStep() {}

    JobStep(UUID tenantId, UUID jobId, int position, String title, String details) {
        setTenantId(tenantId);
        this.jobId = jobId;
        this.position = position;
        this.title = title;
        this.details = details;
    }

    void giveAs(UUID task) {
        taskId = task;
    }

    public UUID getJobId() {
        return jobId;
    }

    public int getPosition() {
        return position;
    }

    public String getTitle() {
        return title;
    }

    public String getDetails() {
        return details;
    }

    public UUID getTaskId() {
        return taskId;
    }
}
