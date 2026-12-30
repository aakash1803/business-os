package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import com.businessos.lead.SaleTerms;
import com.businessos.lead.ServiceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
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

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 20)
    private ServiceType type;

    @Column(name = "prompt", updatable = false, length = 4000)
    private String prompt;

    @Column(name = "before_payment", nullable = false, updatable = false)
    private boolean beforePayment;

    /** Set when the work is finished on the client's page rather than through a task. */
    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "completed_by")
    private UUID completedBy;

    protected JobStep() {}

    JobStep(UUID tenantId, UUID jobId, int position, SaleTerms.Step sold) {
        setTenantId(tenantId);
        this.jobId = jobId;
        this.position = position;
        this.title = sold.title();
        this.details = sold.details();
        this.type = sold.type() == null ? ServiceType.GENERAL : sold.type();
        this.prompt = sold.prompt();
        this.beforePayment = sold.beforePayment();
    }

    /** Content is made by whoever sold it; campaigns and other work are handed out. */
    boolean madeBySeller() {
        return type == ServiceType.TEXT || type == ServiceType.IMAGE
                || type == ServiceType.VIDEO || type == ServiceType.WEBSITE;
    }

    void complete(UUID user) {
        completedAt = Instant.now();
        completedBy = user;
    }

    void reopen() {
        completedAt = null;
        completedBy = null;
    }

    public ServiceType getType() {
        return type;
    }

    public String getPrompt() {
        return prompt;
    }

    public boolean isBeforePayment() {
        return beforePayment;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public UUID getCompletedBy() {
        return completedBy;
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
