package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One message of the conversation about one service of a work. Only its approval changes. */
@Entity
@Table(name = "ai_message")
public class AiMessage extends TenantBaseEntity {

    public enum Role { SENT, REPLY }

    /** Something imported into a message: client details, a picture or a saved prompt. */
    public record Block(String key, String label, String text, String image) {}

    @Column(name = "job_id", nullable = false, updatable = false)
    private UUID jobId;

    @Column(name = "step_id", nullable = false, updatable = false)
    private UUID stepId;

    @Column(name = "position", nullable = false, updatable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, updatable = false, length = 8)
    private Role role;

    @Column(name = "provider", nullable = false, updatable = false, length = 20)
    private String provider;

    @Column(name = "content", nullable = false, updatable = false, columnDefinition = "text")
    private String content;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "blocks", nullable = false, updatable = false)
    private List<Block> blocks;

    @Column(name = "approved", nullable = false)
    private boolean approved;

    protected AiMessage() {}

    AiMessage(
            UUID tenantId, UUID jobId, UUID stepId, int position, Role role, String provider,
            String content, List<Block> blocks) {
        setTenantId(tenantId);
        this.jobId = jobId;
        this.stepId = stepId;
        this.position = position;
        this.role = role;
        this.provider = provider;
        this.content = content;
        this.blocks = blocks;
    }

    void approve(boolean value) {
        approved = value;
    }

    public UUID getJobId() {
        return jobId;
    }

    public UUID getStepId() {
        return stepId;
    }

    public Role getRole() {
        return role;
    }

    public String getProvider() {
        return provider;
    }

    public String getContent() {
        return content;
    }

    public List<Block> getBlocks() {
        return blocks;
    }

    public boolean isApproved() {
        return approved;
    }
}
