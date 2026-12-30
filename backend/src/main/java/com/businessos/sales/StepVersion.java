package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One attempt at a step: a piece of text, or a file kept on the employee's computer. */
@Entity
@Table(name = "job_step_version")
public class StepVersion extends TenantBaseEntity {

    @Column(name = "step_id", nullable = false, updatable = false)
    private UUID stepId;

    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    @Column(name = "content", updatable = false, length = 10000)
    private String content;

    @Column(name = "file_name", updatable = false, length = 500)
    private String fileName;

    @Column(name = "file_size", updatable = false)
    private Long fileSize;

    /** When the client said yes to this one. */
    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "approved_by")
    private UUID approvedBy;

    protected StepVersion() {}

    StepVersion(
            UUID tenantId,
            UUID stepId,
            int number,
            String content,
            String fileName,
            Long fileSize) {
        setTenantId(tenantId);
        this.stepId = stepId;
        this.number = number;
        this.content = content;
        this.fileName = fileName;
        this.fileSize = fileSize;
    }

    void approve(UUID user) {
        approvedAt = Instant.now();
        approvedBy = user;
    }

    void withdrawApproval() {
        approvedAt = null;
        approvedBy = null;
    }

    public UUID getStepId() {
        return stepId;
    }

    public int getNumber() {
        return number;
    }

    public String getContent() {
        return content;
    }

    public String getFileName() {
        return fileName;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }
}
