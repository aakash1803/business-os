-- Incentives for general tasks, recording that they were paid, and what jobs really cost.
ALTER TABLE task_type ADD COLUMN incentive_amount NUMERIC(12, 2) CHECK (incentive_amount > 0);
ALTER TABLE task
    ADD COLUMN incentive_amount NUMERIC(12, 2) CHECK (incentive_amount > 0),
    -- Empty until the owner decides.
    ADD COLUMN incentive_state VARCHAR(32) CHECK (incentive_state IN ('APPROVED', 'DECLINED'));

CREATE TABLE payout (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    membership_id UUID NOT NULL REFERENCES tenant_membership (id),
    amount NUMERIC(12, 2) NOT NULL CHECK (amount > 0),
    paid_on DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);

-- An earning comes from a sale or from a task, never both.
ALTER TABLE incentive
    ALTER COLUMN payment_id DROP NOT NULL,
    ADD COLUMN task_id UUID UNIQUE REFERENCES task (id),
    ADD COLUMN payout_id UUID REFERENCES payout (id),
    ADD CONSTRAINT ck_incentive_source CHECK ((payment_id IS NULL) <> (task_id IS NULL));
CREATE INDEX idx_incentive_member ON incentive (tenant_id, membership_id, earned_on);

-- Actual spend by cost line position; a missing entry means the planned figure stands.
ALTER TABLE job ADD COLUMN actual_costs JSONB NOT NULL DEFAULT '{}';
