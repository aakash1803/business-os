-- Training the owner sets for each role, done in order. Required items hold back lead work.
ALTER TABLE stored_file DROP CONSTRAINT stored_file_purpose_check;
ALTER TABLE stored_file ADD CONSTRAINT stored_file_purpose_check
    CHECK (purpose IN ('AADHAAR', 'NDA', 'TRAINING'));

CREATE TABLE training_item (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES tenant_role (id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    title VARCHAR(200) NOT NULL,
    url VARCHAR(2000),
    file_id UUID REFERENCES stored_file (id),
    required BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT chk_training_item_source CHECK ((url IS NULL) <> (file_id IS NULL))
);
CREATE INDEX idx_training_item_role ON training_item (role_id, position);

CREATE TABLE training_progress (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    membership_id UUID NOT NULL REFERENCES tenant_membership (id) ON DELETE CASCADE,
    item_id UUID NOT NULL REFERENCES training_item (id) ON DELETE CASCADE,
    completed_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT uk_training_progress UNIQUE (membership_id, item_id)
);
