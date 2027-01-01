-- The AI tool's own session id for one work, model and person. The session itself is on that
-- person's computer.

CREATE TABLE ai_session (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    job_id UUID NOT NULL REFERENCES job (id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    provider VARCHAR(20) NOT NULL,
    session_id VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    UNIQUE (job_id, provider, user_id)
);
CREATE INDEX idx_ai_session_tenant ON ai_session (tenant_id);
