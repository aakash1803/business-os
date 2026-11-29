-- Identity and tenant-management schema for Business OS.
-- Note: created_by and updated_by store actor UUIDs (AppUser.id or SYSTEM_ACTOR_ID sentinel)
-- and intentionally have no foreign key constraints referencing app_user(id).

CREATE TABLE app_user (
    id UUID NOT NULL,
    cognito_sub VARCHAR(255) NOT NULL,
    email VARCHAR(320) NOT NULL,
    name VARCHAR(255),
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_app_user PRIMARY KEY (id),
    CONSTRAINT uk_app_user_cognito_sub UNIQUE (cognito_sub),
    CONSTRAINT chk_app_user_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX idx_app_user_email ON app_user (email);

CREATE TABLE tenant (
    id UUID NOT NULL,
    name VARCHAR(255) NOT NULL,
    business_type VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_tenant PRIMARY KEY (id),
    CONSTRAINT chk_tenant_business_type CHECK (business_type IN ('SALON', 'TIFFIN', 'OTHER')),
    CONSTRAINT chk_tenant_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED'))
);

CREATE INDEX idx_tenant_status ON tenant (status);

CREATE TABLE tenant_membership (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    user_id UUID NOT NULL,
    role VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_tenant_membership PRIMARY KEY (id),
    CONSTRAINT fk_tenant_membership_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_tenant_membership_user FOREIGN KEY (user_id) REFERENCES app_user (id),
    CONSTRAINT uk_tenant_membership_tenant_user UNIQUE (tenant_id, user_id),
    CONSTRAINT chk_tenant_membership_role CHECK (role IN ('OWNER', 'ADMIN', 'MANAGER', 'STAFF')),
    CONSTRAINT chk_tenant_membership_status CHECK (status IN ('ACTIVE', 'INVITED', 'SUSPENDED'))
);

CREATE INDEX idx_tenant_membership_user_id ON tenant_membership (user_id);
CREATE INDEX idx_tenant_membership_tenant_status ON tenant_membership (tenant_id, status);
