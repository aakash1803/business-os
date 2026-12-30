-- Work can start on a lead before anything is paid: a sample is made first, and the same job
-- carries on once the payment is confirmed.

ALTER TABLE job
    ALTER COLUMN payment_id DROP NOT NULL,
    ADD COLUMN lead_id UUID REFERENCES lead (id) ON DELETE CASCADE,
    ADD COLUMN business_details VARCHAR(4000),
    ADD COLUMN language VARCHAR(40);
UPDATE job SET lead_id = p.lead_id FROM lead_payment p WHERE p.id = job.payment_id;
ALTER TABLE job ALTER COLUMN lead_id SET NOT NULL;
CREATE UNIQUE INDEX uk_job_unpaid_lead ON job (lead_id) WHERE payment_id IS NULL;
CREATE INDEX idx_job_lead ON job (lead_id);

ALTER TABLE job_step
    ADD COLUMN type VARCHAR(20) NOT NULL DEFAULT 'GENERAL'
        CHECK (type IN ('TEXT', 'IMAGE', 'VIDEO', 'WEBSITE', 'AD_CAMPAIGN', 'GENERAL')),
    ADD COLUMN prompt VARCHAR(4000),
    ADD COLUMN before_payment BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN completed_at TIMESTAMPTZ,
    ADD COLUMN completed_by UUID;

-- Every attempt is kept. Files stay on the employee's computer; only their name is stored.
CREATE TABLE job_step_version (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    step_id UUID NOT NULL REFERENCES job_step (id) ON DELETE CASCADE,
    number INT NOT NULL,
    content VARCHAR(10000),
    file_name VARCHAR(500),
    file_size BIGINT,
    approved_at TIMESTAMPTZ,
    approved_by UUID,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    UNIQUE (step_id, number)
);
