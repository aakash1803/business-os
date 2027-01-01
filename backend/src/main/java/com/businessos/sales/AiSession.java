package com.businessos.sales;

import com.businessos.common.TenantBaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** Which of a tool's sessions continues one person's work with one model. */
@Entity
@Table(name = "ai_session")
public class AiSession extends TenantBaseEntity {

    @Column(name = "job_id", nullable = false, updatable = false)
    private UUID jobId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "provider", nullable = false, updatable = false, length = 20)
    private String provider;

    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    protected AiSession() {}

    AiSession(UUID tenantId, UUID jobId, UUID userId, String provider) {
        setTenantId(tenantId);
        this.jobId = jobId;
        this.userId = userId;
        this.provider = provider;
    }

    void use(String id) {
        sessionId = id;
    }

    public String getProvider() {
        return provider;
    }

    public String getSessionId() {
        return sessionId;
    }
}
