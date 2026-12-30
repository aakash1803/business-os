-- Onboarding now also needs an Aadhaar copy and, once the owner has uploaded one, a signed NDA.
CREATE TABLE stored_file (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    purpose VARCHAR(16) NOT NULL CHECK (purpose IN ('AADHAAR', 'NDA')),
    file_name VARCHAR(200) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    storage_key VARCHAR(200) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);

CREATE TABLE nda_version (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    version INTEGER NOT NULL,
    file_id UUID NOT NULL REFERENCES stored_file (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT uk_nda_version UNIQUE (tenant_id, version)
);

CREATE TABLE nda_signature (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    membership_id UUID NOT NULL REFERENCES tenant_membership (id) ON DELETE CASCADE,
    nda_version_id UUID NOT NULL REFERENCES nda_version (id) ON DELETE CASCADE,
    typed_name VARCHAR(200) NOT NULL,
    signed_at TIMESTAMPTZ NOT NULL,
    ip_address VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT uk_nda_signature UNIQUE (membership_id, nda_version_id)
);

ALTER TABLE tenant_membership
    ADD COLUMN block VARCHAR(100),
    ADD COLUMN pincode VARCHAR(6),
    ADD COLUMN aadhaar_file_id UUID REFERENCES stored_file (id) ON DELETE SET NULL;

-- Nobody has uploaded an Aadhaar copy yet, so every employee is asked for what is missing.
-- The flag is ignored for owners; it applies if one is later made an employee.
UPDATE tenant_membership SET onboarding_pending = TRUE;
