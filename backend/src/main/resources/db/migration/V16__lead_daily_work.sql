ALTER TABLE lead
    ADD COLUMN unanswered_attempts INTEGER NOT NULL DEFAULT 0,
    -- Set after too many unanswered calls: no more tasks until the owner reassigns it.
    ADD COLUMN needs_review BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE lead_activity
    ADD COLUMN outcome VARCHAR(32),
    ADD COLUMN status VARCHAR(32),
    ADD COLUMN follow_up_date DATE,
    ADD COLUMN note VARCHAR(2000);

CREATE TABLE lead_task (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    lead_id UUID NOT NULL,
    membership_id UUID NOT NULL,
    type VARCHAR(32) NOT NULL,
    kind VARCHAR(32) NOT NULL,
    state VARCHAR(32) NOT NULL,
    due_date DATE NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_lead_task PRIMARY KEY (id),
    CONSTRAINT fk_lead_task_lead FOREIGN KEY (lead_id) REFERENCES lead (id),
    CONSTRAINT fk_lead_task_membership FOREIGN KEY (membership_id) REFERENCES tenant_membership (id)
);

CREATE INDEX idx_lead_task_member ON lead_task (tenant_id, membership_id, due_date, state);
CREATE UNIQUE INDEX uk_lead_task_pending ON lead_task (lead_id, type, due_date) WHERE state = 'PENDING';

CREATE TABLE lead_settings (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    default_daily_limit INTEGER NOT NULL,
    last_noon_run DATE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_lead_settings PRIMARY KEY (id),
    CONSTRAINT fk_lead_settings_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT uk_lead_settings_tenant UNIQUE (tenant_id)
);

-- Employees whose daily count differs from the business default.
CREATE TABLE lead_daily_limit (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    membership_id UUID NOT NULL,
    daily_limit INTEGER NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_lead_daily_limit PRIMARY KEY (id),
    CONSTRAINT fk_lead_daily_limit_membership FOREIGN KEY (membership_id) REFERENCES tenant_membership (id),
    CONSTRAINT uk_lead_daily_limit_membership UNIQUE (membership_id)
);
