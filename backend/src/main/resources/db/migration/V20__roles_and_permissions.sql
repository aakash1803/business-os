-- The owner defines roles and what each may do. A membership is now either OWNER or STAFF (an
-- employee); what an employee may do comes from their roles.

CREATE TABLE tenant_role (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    name VARCHAR(60) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_tenant_role PRIMARY KEY (id),
    CONSTRAINT fk_tenant_role_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX uk_tenant_role_name ON tenant_role (tenant_id, lower(name));

CREATE TABLE tenant_role_permission (
    role_id UUID NOT NULL,
    permission VARCHAR(32) NOT NULL,
    CONSTRAINT pk_tenant_role_permission PRIMARY KEY (role_id, permission),
    CONSTRAINT fk_tenant_role_permission_role FOREIGN KEY (role_id) REFERENCES tenant_role (id) ON DELETE CASCADE
);

CREATE TABLE membership_role (
    membership_id UUID NOT NULL,
    role_id UUID NOT NULL,
    CONSTRAINT pk_membership_role PRIMARY KEY (membership_id, role_id),
    CONSTRAINT fk_membership_role_membership FOREIGN KEY (membership_id) REFERENCES tenant_membership (id) ON DELETE CASCADE,
    CONSTRAINT fk_membership_role_role FOREIGN KEY (role_id) REFERENCES tenant_role (id)
);

CREATE TABLE invitation_role (
    invitation_id UUID NOT NULL,
    role_id UUID NOT NULL,
    CONSTRAINT pk_invitation_role PRIMARY KEY (invitation_id, role_id),
    CONSTRAINT fk_invitation_role_invitation FOREIGN KEY (invitation_id) REFERENCES tenant_invitation (id) ON DELETE CASCADE,
    CONSTRAINT fk_invitation_role_role FOREIGN KEY (role_id) REFERENCES tenant_role (id) ON DELETE CASCADE
);

-- Starter roles, so current Managers and Staff keep the access they have today.
INSERT INTO tenant_role (id, tenant_id, name, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), used.tenant_id, initcap(used.role), now(), actor.id, now(), actor.id
FROM (
    SELECT tenant_id, role FROM tenant_membership WHERE role IN ('MANAGER', 'STAFF')
    UNION
    SELECT tenant_id, role FROM tenant_invitation WHERE status = 'PENDING'
) AS used
CROSS JOIN LATERAL (
    SELECT COALESCE(
        (SELECT m.user_id FROM tenant_membership m
         WHERE m.tenant_id = used.tenant_id AND m.role = 'OWNER' ORDER BY m.created_at LIMIT 1),
        '00000000-0000-0000-0000-000000000000'::uuid) AS id
) AS actor;

INSERT INTO tenant_role_permission (role_id, permission)
SELECT id, 'RECORDS_MANAGE' FROM tenant_role WHERE name = 'Manager';

INSERT INTO membership_role (membership_id, role_id)
SELECT m.id, r.id FROM tenant_membership m
JOIN tenant_role r ON r.tenant_id = m.tenant_id AND r.name = initcap(m.role);

INSERT INTO invitation_role (invitation_id, role_id)
SELECT i.id, r.id FROM tenant_invitation i
JOIN tenant_role r ON r.tenant_id = i.tenant_id AND r.name = initcap(i.role)
WHERE i.status = 'PENDING';

-- Admin is another name for Owner.
ALTER TABLE tenant_membership DROP CONSTRAINT chk_tenant_membership_role;
UPDATE tenant_membership SET role = 'OWNER', onboarding_pending = FALSE WHERE role = 'ADMIN';
UPDATE tenant_membership SET role = 'STAFF' WHERE role = 'MANAGER';
ALTER TABLE tenant_membership ADD CONSTRAINT chk_tenant_membership_role CHECK (role IN ('OWNER', 'STAFF'));

ALTER TABLE tenant_invitation DROP CONSTRAINT chk_tenant_invitation_role;
UPDATE tenant_invitation SET role = 'STAFF';
ALTER TABLE tenant_invitation ADD CONSTRAINT chk_tenant_invitation_role CHECK (role = 'STAFF');
