-- A business is usable only while it has an active subscription (paid or referral code).
-- A row with no tenant_id is bought but not yet used: the next business the user creates takes it.

CREATE TABLE referral_code (
    code VARCHAR(64) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    max_redemptions INTEGER,
    expires_at TIMESTAMPTZ,
    CONSTRAINT pk_referral_code PRIMARY KEY (code),
    CONSTRAINT chk_referral_code_normalized CHECK (code = upper(btrim(code)) AND length(code) > 0)
);

INSERT INTO referral_code (code) VALUES ('DEVTRIQ18');

CREATE TABLE tenant_subscription (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    tenant_id UUID,
    source VARCHAR(16) NOT NULL,
    referral_code VARCHAR(64),
    expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_tenant_subscription PRIMARY KEY (id),
    CONSTRAINT fk_tenant_subscription_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_tenant_subscription_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id) ON DELETE CASCADE,
    CONSTRAINT fk_tenant_subscription_code FOREIGN KEY (referral_code) REFERENCES referral_code (code),
    CONSTRAINT chk_tenant_subscription_source CHECK (source IN ('PAID', 'CODE'))
);

-- Each person can use a code once, and holds at most one unused subscription.
CREATE UNIQUE INDEX uk_tenant_subscription_user_code ON tenant_subscription (user_id, referral_code);
CREATE UNIQUE INDEX uk_tenant_subscription_unused ON tenant_subscription (user_id) WHERE tenant_id IS NULL;
CREATE INDEX idx_tenant_subscription_tenant ON tenant_subscription (tenant_id);
