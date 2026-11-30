-- Generic tenant-scoped Orders & Sales Management schema for Business OS (M11).
-- Extends predefined tenant capabilities with ORDERS (default disabled), adds a per-tenant
-- order numbering counter, and introduces sales_order + sales_order_item snapshot tables.
-- Note: created_by and updated_by store actor UUIDs (AppUser.id or SYSTEM_ACTOR_ID sentinel)
-- without foreign key constraints referencing app_user(id), matching V2-V8 conventions.

ALTER TABLE tenant_capability
    DROP CONSTRAINT chk_tenant_capability_key;

ALTER TABLE tenant_capability
    ADD CONSTRAINT chk_tenant_capability_key CHECK (capability IN ('CATALOGUE', 'ORDERS'));

CREATE TABLE tenant_order_counter (
    tenant_id UUID NOT NULL,
    next_number BIGINT NOT NULL DEFAULT 1,
    CONSTRAINT pk_tenant_order_counter PRIMARY KEY (tenant_id),
    CONSTRAINT fk_tenant_order_counter_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT chk_tenant_order_counter_positive CHECK (next_number > 0)
);

CREATE TABLE sales_order (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    order_number VARCHAR(32) NOT NULL,
    customer_id UUID NOT NULL,
    customer_name_snapshot VARCHAR(255) NOT NULL,
    customer_type_snapshot VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    currency_code VARCHAR(3) NOT NULL,
    total_amount NUMERIC(20, 3) NOT NULL,
    notes VARCHAR(2000),
    cancellation_reason VARCHAR(500),
    confirmed_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_sales_order PRIMARY KEY (id),
    CONSTRAINT fk_sales_order_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_sales_order_customer FOREIGN KEY (tenant_id, customer_id)
        REFERENCES customer (tenant_id, id),
    CONSTRAINT uk_sales_order_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT uk_sales_order_tenant_id_currency UNIQUE (tenant_id, id, currency_code),
    CONSTRAINT uk_sales_order_tenant_order_number UNIQUE (tenant_id, order_number),
    CONSTRAINT chk_sales_order_order_number_non_blank CHECK (
        order_number = btrim(order_number) AND length(order_number) > 0
    ),
    CONSTRAINT chk_sales_order_customer_name_non_blank CHECK (
        customer_name_snapshot = btrim(customer_name_snapshot) AND length(customer_name_snapshot) > 0
    ),
    CONSTRAINT chk_sales_order_customer_type CHECK (
        customer_type_snapshot IN ('PERSON', 'ORGANIZATION')
    ),
    CONSTRAINT chk_sales_order_status CHECK (
        status IN ('PENDING', 'CONFIRMED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')
    ),
    CONSTRAINT chk_sales_order_currency CHECK (currency_code ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_sales_order_total_non_negative CHECK (total_amount >= 0)
);

CREATE INDEX idx_sales_order_tenant_created
    ON sales_order (tenant_id, created_at DESC);

CREATE INDEX idx_sales_order_tenant_status_created
    ON sales_order (tenant_id, status, created_at DESC);

CREATE INDEX idx_sales_order_tenant_customer
    ON sales_order (tenant_id, customer_id, created_at DESC);

CREATE TABLE sales_order_item (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    order_id UUID NOT NULL,
    line_number INTEGER NOT NULL,
    catalogue_item_id UUID NOT NULL,
    item_type VARCHAR(32) NOT NULL,
    item_name VARCHAR(160) NOT NULL,
    item_description VARCHAR(2000),
    sku VARCHAR(64),
    unit_label VARCHAR(40),
    duration_minutes INTEGER,
    unit_price NUMERIC(13, 3) NOT NULL,
    currency_code VARCHAR(3) NOT NULL,
    quantity INTEGER NOT NULL,
    line_total NUMERIC(18, 3) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_sales_order_item PRIMARY KEY (id),
    CONSTRAINT fk_sales_order_item_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_sales_order_item_order FOREIGN KEY (tenant_id, order_id)
        REFERENCES sales_order (tenant_id, id),
    CONSTRAINT fk_sales_order_item_order_currency FOREIGN KEY (tenant_id, order_id, currency_code)
        REFERENCES sales_order (tenant_id, id, currency_code),
    CONSTRAINT fk_sales_order_item_catalogue FOREIGN KEY (tenant_id, catalogue_item_id)
        REFERENCES catalogue_item (tenant_id, id),
    CONSTRAINT uk_sales_order_item_line UNIQUE (tenant_id, order_id, line_number),
    CONSTRAINT chk_sales_order_item_line_positive CHECK (line_number > 0),
    CONSTRAINT chk_sales_order_item_type CHECK (item_type IN ('PRODUCT', 'SERVICE')),
    CONSTRAINT chk_sales_order_item_name_non_blank CHECK (
        item_name = btrim(item_name) AND length(item_name) > 0
    ),
    CONSTRAINT chk_sales_order_item_quantity_positive CHECK (quantity > 0),
    CONSTRAINT chk_sales_order_item_unit_price_non_negative CHECK (unit_price >= 0),
    CONSTRAINT chk_sales_order_item_line_total_non_negative CHECK (line_total >= 0),
    CONSTRAINT chk_sales_order_item_currency CHECK (currency_code ~ '^[A-Z]{3}$'),
    CONSTRAINT chk_sales_order_item_line_total_exact CHECK (
        line_total = unit_price * quantity
    ),
    CONSTRAINT chk_sales_order_item_duration CHECK (
        (item_type = 'SERVICE' AND (duration_minutes IS NULL OR duration_minutes > 0))
        OR (item_type = 'PRODUCT' AND duration_minutes IS NULL)
    ),
    CONSTRAINT chk_sales_order_item_sku CHECK (
        (item_type = 'PRODUCT' AND (sku IS NULL OR (sku = btrim(sku) AND length(sku) > 0)))
        OR (item_type = 'SERVICE' AND sku IS NULL)
    )
);

CREATE INDEX idx_sales_order_item_tenant_order
    ON sales_order_item (tenant_id, order_id, line_number);

CREATE INDEX idx_sales_order_item_tenant_catalogue
    ON sales_order_item (tenant_id, catalogue_item_id);
