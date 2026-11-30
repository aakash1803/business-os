-- Team invitation schema for Business OS (M9).
-- Stores single-use tenant-scoped employee invitations keyed by SHA-256 token hashes.
-- Historical records (ACCEPTED, REVOKED, EXPIRED) are preserved for auditability.
-- Note: created_by and updated_by store actor UUIDs (AppUser.id or SYSTEM_ACTOR_ID sentinel)
-- without foreign key constraints referencing app_user(id), matching V2-V5 conventions.

CREATE TABLE tenant_invitation (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    email VARCHAR(320) NOT NULL,
    role VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    invited_by_user_id UUID NOT NULL,
    accepted_at TIMESTAMPTZ,
    accepted_by_user_id UUID,
    revoked_at TIMESTAMPTZ,
    revoked_by_user_id UUID,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_tenant_invitation PRIMARY KEY (id),
    CONSTRAINT fk_tenant_invitation_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_tenant_invitation_invited_by FOREIGN KEY (invited_by_user_id) REFERENCES app_user (id),
    CONSTRAINT fk_tenant_invitation_accepted_by FOREIGN KEY (accepted_by_user_id) REFERENCES app_user (id),
    CONSTRAINT fk_tenant_invitation_revoked_by FOREIGN KEY (revoked_by_user_id) REFERENCES app_user (id),
    CONSTRAINT uk_tenant_invitation_token_hash UNIQUE (token_hash),
    CONSTRAINT chk_tenant_invitation_email_normalized CHECK (
        email = lower(btrim(email)) AND length(email) > 0
    ),
    CONSTRAINT chk_tenant_invitation_role CHECK (role IN ('MANAGER', 'STAFF')),
    CONSTRAINT chk_tenant_invitation_status CHECK (
        status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED')
    ),
    CONSTRAINT chk_tenant_invitation_token_hash_non_blank CHECK (
        length(btrim(token_hash)) > 0
    ),
    CONSTRAINT chk_tenant_invitation_acceptance_metadata CHECK (
        (status = 'ACCEPTED' AND accepted_at IS NOT NULL AND accepted_by_user_id IS NOT NULL)
        OR (status <> 'ACCEPTED' AND accepted_at IS NULL AND accepted_by_user_id IS NULL)
    ),
    CONSTRAINT chk_tenant_invitation_revocation_metadata CHECK (
        (status = 'REVOKED' AND revoked_at IS NOT NULL AND revoked_by_user_id IS NOT NULL)
        OR (status <> 'REVOKED' AND revoked_at IS NULL AND revoked_by_user_id IS NULL)
    )
);

CREATE UNIQUE INDEX uk_tenant_invitation_pending_email
    ON tenant_invitation (tenant_id, email)
    WHERE status = 'PENDING';

CREATE INDEX idx_tenant_invitation_tenant_status_expires
    ON tenant_invitation (tenant_id, status, expires_at);
