-- Money a lead has paid, as recorded by hand.
CREATE TABLE lead_payment (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    lead_id UUID NOT NULL,
    amount NUMERIC(12, 2) NOT NULL,
    paid_on DATE NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_lead_payment PRIMARY KEY (id),
    CONSTRAINT fk_lead_payment_lead FOREIGN KEY (lead_id) REFERENCES lead (id),
    CONSTRAINT ck_lead_payment_amount CHECK (amount > 0)
);

CREATE INDEX idx_lead_payment_tenant_date ON lead_payment (tenant_id, paid_on);

ALTER TABLE lead_activity
    ADD COLUMN amount NUMERIC(12, 2);
