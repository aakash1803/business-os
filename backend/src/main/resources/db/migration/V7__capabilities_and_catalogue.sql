-- Generic business capabilities and Products & Services catalogue schema for Business OS (M10).
-- Supports predefined tenant capability enablement and a shared catalogue_item table
-- with PRODUCT/SERVICE discrimination and optional tenant-scoped categories.
-- Note: created_by and updated_by store actor UUIDs (AppUser.id or SYSTEM_ACTOR_ID sentinel)
-- without foreign key constraints referencing app_user(id), matching V2-V6 conventions.

CREATE TABLE tenant_capability (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    capability VARCHAR(64) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_tenant_capability PRIMARY KEY (id),
    CONSTRAINT fk_tenant_capability_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT uk_tenant_capability_tenant_key UNIQUE (tenant_id, capability),
    CONSTRAINT chk_tenant_capability_key CHECK (capability IN ('CATALOGUE'))
);

CREATE TABLE catalogue_category (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(255),
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_catalogue_category PRIMARY KEY (id),
    CONSTRAINT fk_catalogue_category_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT uk_catalogue_category_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_catalogue_category_name_non_blank CHECK (
        name = btrim(name) AND length(name) > 0
    ),
    CONSTRAINT chk_catalogue_category_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE UNIQUE INDEX uk_catalogue_category_tenant_lower_name
    ON catalogue_category (tenant_id, lower(name));

CREATE INDEX idx_catalogue_category_tenant_status_name
    ON catalogue_category (tenant_id, status, name);

CREATE TABLE catalogue_item (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    category_id UUID,
    item_type VARCHAR(32) NOT NULL,
    name VARCHAR(160) NOT NULL,
    description VARCHAR(2000),
    sku VARCHAR(64),
    price_amount NUMERIC(12, 2),
    currency_code VARCHAR(3),
    unit_label VARCHAR(40),
    duration_minutes INTEGER,
    is_available BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_catalogue_item PRIMARY KEY (id),
    CONSTRAINT fk_catalogue_item_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_catalogue_item_category FOREIGN KEY (tenant_id, category_id)
        REFERENCES catalogue_category (tenant_id, id),
    CONSTRAINT uk_catalogue_item_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_catalogue_item_type CHECK (item_type IN ('PRODUCT', 'SERVICE')),
    CONSTRAINT chk_catalogue_item_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT chk_catalogue_item_name_non_blank CHECK (
        name = btrim(name) AND length(name) > 0
    ),
    CONSTRAINT chk_catalogue_item_price_pair CHECK (
        (price_amount IS NULL AND currency_code IS NULL)
        OR (
            price_amount IS NOT NULL
            AND currency_code IS NOT NULL
            AND price_amount >= 0
            AND currency_code ~ '^[A-Z]{3}$'
        )
    ),
    CONSTRAINT chk_catalogue_item_service_duration CHECK (
        (item_type = 'SERVICE' AND (duration_minutes IS NULL OR duration_minutes > 0))
        OR (item_type = 'PRODUCT' AND duration_minutes IS NULL)
    ),
    CONSTRAINT chk_catalogue_item_product_sku CHECK (
        (item_type = 'PRODUCT' AND (sku IS NULL OR (sku = btrim(sku) AND length(sku) > 0)))
        OR (item_type = 'SERVICE' AND sku IS NULL)
    )
);

CREATE UNIQUE INDEX uk_catalogue_item_tenant_sku
    ON catalogue_item (tenant_id, lower(sku))
    WHERE sku IS NOT NULL;

CREATE INDEX idx_catalogue_item_tenant_status_name
    ON catalogue_item (tenant_id, status, name);

CREATE INDEX idx_catalogue_item_tenant_type_category
    ON catalogue_item (tenant_id, item_type, category_id);
