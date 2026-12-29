CREATE TABLE lead (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    phone VARCHAR(16) NOT NULL,
    source VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    -- Empty while the lead waits in the pool.
    assigned_membership_id UUID,
    customer_id UUID NOT NULL,
    next_follow_up_date DATE,
    version BIGINT NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_lead PRIMARY KEY (id),
    CONSTRAINT fk_lead_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_lead_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customer (tenant_id, id),
    CONSTRAINT fk_lead_membership FOREIGN KEY (assigned_membership_id) REFERENCES tenant_membership (id),
    CONSTRAINT uk_lead_tenant_phone UNIQUE (tenant_id, phone)
);

CREATE INDEX idx_lead_assignee ON lead (tenant_id, assigned_membership_id, next_follow_up_date);
CREATE INDEX idx_lead_status ON lead (tenant_id, status);
CREATE INDEX idx_lead_customer ON lead (tenant_id, customer_id);

-- History: rows are only ever added.
CREATE TABLE lead_activity (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    lead_id UUID NOT NULL,
    type VARCHAR(32) NOT NULL,
    -- The employee the lead was given to, when the activity is an assignment.
    membership_id UUID,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_lead_activity PRIMARY KEY (id),
    CONSTRAINT fk_lead_activity_lead FOREIGN KEY (lead_id) REFERENCES lead (id),
    CONSTRAINT fk_lead_activity_membership FOREIGN KEY (membership_id) REFERENCES tenant_membership (id)
);

CREATE INDEX idx_lead_activity_lead ON lead_activity (lead_id, created_at);

CREATE TABLE lead_import (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    total INTEGER NOT NULL,
    added INTEGER NOT NULL,
    duplicate INTEGER NOT NULL,
    invalid INTEGER NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_lead_import PRIMARY KEY (id),
    CONSTRAINT fk_lead_import_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id)
);

-- Lets an upload find existing customers however their number was typed.
CREATE INDEX idx_customer_phone_digits
    ON customer (tenant_id, right(regexp_replace(phone, '[^0-9]', '', 'g'), 10))
    WHERE phone IS NOT NULL;
