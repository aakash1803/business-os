-- Generic multi-tenant customer management schema for Business OS.
-- Note: created_by and updated_by store actor UUIDs (AppUser.id or SYSTEM_ACTOR_ID sentinel)
-- without foreign key constraints referencing app_user(id), matching V2 and V3 conventions.

CREATE TABLE customer (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    customer_type VARCHAR(32) NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    first_name VARCHAR(100),
    last_name VARCHAR(100),
    email VARCHAR(320),
    phone VARCHAR(32),
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_customer PRIMARY KEY (id),
    CONSTRAINT fk_customer_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT uk_customer_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_customer_type CHECK (customer_type IN ('PERSON', 'ORGANIZATION')),
    CONSTRAINT chk_customer_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX idx_customer_tenant_status_name ON customer (tenant_id, status, display_name);
CREATE INDEX idx_customer_tenant_email_lower ON customer (tenant_id, LOWER(email)) WHERE email IS NOT NULL;
CREATE INDEX idx_customer_tenant_phone ON customer (tenant_id, phone) WHERE phone IS NOT NULL;

CREATE TABLE customer_address (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    address_type VARCHAR(32) NOT NULL,
    label VARCHAR(100),
    address_line1 VARCHAR(255) NOT NULL,
    address_line2 VARCHAR(255),
    city VARCHAR(100),
    state VARCHAR(100),
    postal_code VARCHAR(32),
    country_code VARCHAR(2),
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_customer_address PRIMARY KEY (id),
    CONSTRAINT fk_customer_address_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_customer_address_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customer (tenant_id, id),
    CONSTRAINT chk_customer_address_type CHECK (address_type IN ('BILLING', 'SHIPPING', 'HOME', 'WORK', 'OTHER'))
);

CREATE UNIQUE INDEX uk_customer_address_primary
    ON customer_address (tenant_id, customer_id)
    WHERE is_primary = TRUE;
CREATE INDEX idx_customer_address_tenant_customer
    ON customer_address (tenant_id, customer_id);

CREATE TABLE customer_note (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    content VARCHAR(2000) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_customer_note PRIMARY KEY (id),
    CONSTRAINT fk_customer_note_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_customer_note_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customer (tenant_id, id)
);

CREATE INDEX idx_customer_note_tenant_customer_created
    ON customer_note (tenant_id, customer_id, created_at DESC);

CREATE TABLE customer_tag (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    name VARCHAR(64) NOT NULL,
    color VARCHAR(7),
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_customer_tag PRIMARY KEY (id),
    CONSTRAINT fk_customer_tag_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT uk_customer_tag_tenant_id_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX uk_customer_tag_tenant_lower_name
    ON customer_tag (tenant_id, LOWER(name));

CREATE TABLE customer_tag_mapping (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    tag_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_customer_tag_mapping PRIMARY KEY (id),
    CONSTRAINT fk_customer_tag_mapping_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_customer_tag_mapping_customer FOREIGN KEY (tenant_id, customer_id) REFERENCES customer (tenant_id, id),
    CONSTRAINT fk_customer_tag_mapping_tag FOREIGN KEY (tenant_id, tag_id) REFERENCES customer_tag (tenant_id, id),
    CONSTRAINT uk_customer_tag_mapping_tenant_customer_tag UNIQUE (tenant_id, customer_id, tag_id)
);

CREATE INDEX idx_customer_tag_mapping_tenant_tag_customer
    ON customer_tag_mapping (tenant_id, tag_id, customer_id);
