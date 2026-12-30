-- What the business sells and delivers, and payments that the owner confirms before they count.
CREATE TABLE service (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL,
    steps JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);
CREATE UNIQUE INDEX uk_service_name ON service (tenant_id, LOWER(name));

ALTER TABLE billing_plan
    ADD COLUMN service_id UUID REFERENCES service (id) ON DELETE SET NULL,
    ADD COLUMN cost_lines JSONB NOT NULL DEFAULT '[]';

CREATE TABLE money_settings (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL UNIQUE REFERENCES tenant (id) ON DELETE CASCADE,
    gst_percent NUMERIC(5, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);

ALTER TABLE lead_payment
    ADD COLUMN status VARCHAR(32) NOT NULL DEFAULT 'CONFIRMED'
        CHECK (status IN ('REPORTED', 'CONFIRMED', 'REJECTED')),
    -- What was sold, copied when the sale was recorded so later edits change nothing.
    ADD COLUMN terms JSONB,
    ADD COLUMN seller_membership_id UUID REFERENCES tenant_membership (id),
    ADD COLUMN previous_status_id UUID REFERENCES lead_status (id),
    ADD COLUMN decided_at TIMESTAMPTZ,
    ADD COLUMN reject_reason VARCHAR(500);
ALTER TABLE lead_payment ALTER COLUMN status DROP DEFAULT;

-- Payments recorded before this keep counting. They earn no incentive.
UPDATE lead_payment p SET seller_membership_id = m.id
FROM tenant_membership m
WHERE m.tenant_id = p.tenant_id AND m.user_id = p.created_by AND m.role <> 'OWNER';

CREATE TABLE job (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    payment_id UUID NOT NULL UNIQUE REFERENCES lead_payment (id),
    title VARCHAR(200) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);

CREATE TABLE job_step (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    job_id UUID NOT NULL REFERENCES job (id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    title VARCHAR(100) NOT NULL,
    details VARCHAR(1000),
    task_id UUID REFERENCES task (id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);
CREATE INDEX idx_job_step_job ON job_step (job_id, position);

-- One row per earning. Never edited.
CREATE TABLE incentive (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    membership_id UUID NOT NULL REFERENCES tenant_membership (id),
    payment_id UUID NOT NULL UNIQUE REFERENCES lead_payment (id),
    amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    earned_on DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);

-- A delivery step of a sale, which "copy previous day" must not repeat.
ALTER TABLE task ADD COLUMN job_work BOOLEAN NOT NULL DEFAULT FALSE;
