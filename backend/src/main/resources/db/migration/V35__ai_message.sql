-- What was said to an AI model for one service of a work, what came back, and which answer was
-- approved.

CREATE TABLE ai_message (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    job_id UUID NOT NULL REFERENCES job (id) ON DELETE CASCADE,
    step_id UUID NOT NULL REFERENCES job_step (id) ON DELETE CASCADE,
    position INT NOT NULL,
    role VARCHAR(8) NOT NULL CHECK (role IN ('SENT', 'REPLY')),
    provider VARCHAR(20) NOT NULL,
    content TEXT NOT NULL,
    blocks JSONB NOT NULL,
    approved BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    UNIQUE (step_id, position)
);
CREATE INDEX idx_ai_message_job ON ai_message (job_id);
CREATE INDEX idx_ai_message_tenant ON ai_message (tenant_id);
CREATE UNIQUE INDEX uk_ai_message_approved ON ai_message (step_id) WHERE approved;
