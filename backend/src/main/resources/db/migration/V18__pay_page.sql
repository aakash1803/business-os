-- The accounts customers pay into, the plans they see and each employee's link.
CREATE TABLE payment_account (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    label VARCHAR(100) NOT NULL,
    payee_name VARCHAR(100) NOT NULL,
    upi_id VARCHAR(321) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_payment_account PRIMARY KEY (id),
    CONSTRAINT fk_payment_account_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id)
);

CREATE TABLE billing_plan (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    name VARCHAR(100),
    amount NUMERIC(12, 2) NOT NULL,
    features VARCHAR(2000) NOT NULL,
    button_label VARCHAR(60),
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_billing_plan PRIMARY KEY (id),
    CONSTRAINT fk_billing_plan_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT ck_billing_plan_amount CHECK (amount > 0)
);

CREATE TABLE pay_link (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    membership_id UUID NOT NULL,
    account_id UUID,
    token VARCHAR(64) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_pay_link PRIMARY KEY (id),
    CONSTRAINT fk_pay_link_membership FOREIGN KEY (membership_id) REFERENCES tenant_membership (id),
    CONSTRAINT fk_pay_link_account FOREIGN KEY (account_id) REFERENCES payment_account (id),
    CONSTRAINT uk_pay_link_membership UNIQUE (membership_id),
    CONSTRAINT uk_pay_link_token UNIQUE (token)
);

-- Who changed where money goes, and when. Never edited.
CREATE TABLE payment_account_change (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    description VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_payment_account_change PRIMARY KEY (id),
    CONSTRAINT fk_payment_account_change_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id)
);
