-- Business profile and configuration tables for tenant workspaces.
-- Note: created_by and updated_by store actor UUIDs (AppUser.id or SYSTEM_ACTOR_ID sentinel)
-- without foreign key constraints referencing app_user(id), matching V2 conventions.

CREATE TABLE tenant_profile (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    description VARCHAR(1000),
    phone VARCHAR(32),
    email VARCHAR(320),
    website VARCHAR(512),
    address_line1 VARCHAR(255),
    address_line2 VARCHAR(255),
    city VARCHAR(100),
    state VARCHAR(100),
    postal_code VARCHAR(32),
    country_code VARCHAR(2),
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_tenant_profile PRIMARY KEY (id),
    CONSTRAINT fk_tenant_profile_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT uk_tenant_profile_tenant_id UNIQUE (tenant_id)
);

CREATE TABLE tenant_configuration (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    preferred_language VARCHAR(35) NOT NULL,
    timezone VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_tenant_configuration PRIMARY KEY (id),
    CONSTRAINT fk_tenant_configuration_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT uk_tenant_configuration_tenant_id UNIQUE (tenant_id)
);

-- Initialize neutral defaults for any tenants created prior to V3.
INSERT INTO tenant_configuration (
    id,
    tenant_id,
    preferred_language,
    timezone,
    created_at,
    created_by,
    updated_at,
    updated_by
)
SELECT
    gen_random_uuid(),
    id,
    'en',
    'UTC',
    created_at,
    created_by,
    updated_at,
    updated_by
FROM tenant
WHERE NOT EXISTS (
    SELECT 1
    FROM tenant_configuration tc
    WHERE tc.tenant_id = tenant.id
);
