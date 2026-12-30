-- How an ad campaign is going. Every entry is kept; the newest is where it stands.
CREATE TABLE campaign_update (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    step_id UUID NOT NULL REFERENCES job_step (id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL CHECK (status IN ('PLANNED', 'RUNNING', 'PAUSED', 'COMPLETED')),
    spent NUMERIC(12, 2) CHECK (spent >= 0),
    results VARCHAR(2000),
    feedback VARCHAR(2000),
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);
CREATE INDEX idx_campaign_update_step ON campaign_update (step_id, created_at);
