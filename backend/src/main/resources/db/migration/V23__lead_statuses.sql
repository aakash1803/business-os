-- Lead statuses become each business's own. The category is what the code relies on.
CREATE TABLE lead_status (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    name VARCHAR(50) NOT NULL,
    category VARCHAR(32) NOT NULL
        CHECK (category IN ('OPEN', 'WON', 'LOST', 'INVALID', 'DO_NOT_CONTACT')),
    -- Set on the statuses the application puts on a lead by itself.
    built_in VARCHAR(32),
    takes_payment BOOLEAN NOT NULL,
    position INTEGER NOT NULL,
    retired BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT uk_lead_status_built_in UNIQUE (tenant_id, built_in)
);
CREATE UNIQUE INDEX uk_lead_status_name ON lead_status (tenant_id, LOWER(name)) WHERE NOT retired;

-- Every existing business starts with the statuses its leads already use.
CREATE TEMPORARY TABLE old_status (
    old VARCHAR(32), name VARCHAR(50), category VARCHAR(32),
    built_in VARCHAR(32), takes_payment BOOLEAN, position INTEGER
) ON COMMIT DROP;
INSERT INTO old_status VALUES
    ('NEW', 'New', 'OPEN', 'NEW', FALSE, 0),
    ('INTERESTED', 'Interested', 'OPEN', NULL, FALSE, 1),
    ('FOLLOW_UP', 'Follow-up', 'OPEN', NULL, FALSE, 2),
    ('READY_FOR_PAYMENT', 'Ready for payment', 'OPEN', NULL, TRUE, 3),
    ('CONVERTED', 'Converted', 'WON', 'CONVERTED', FALSE, 4),
    ('NOT_INTERESTED', 'Not interested', 'LOST', NULL, FALSE, 5),
    ('DO_NOT_CONTACT', 'Do not contact', 'DO_NOT_CONTACT', 'DO_NOT_CONTACT', FALSE, 6),
    ('INVALID', 'Invalid', 'INVALID', 'INVALID', FALSE, 7);

INSERT INTO lead_status (id, tenant_id, name, category, built_in, takes_payment, position,
                         retired, created_at, created_by, updated_at, updated_by)
SELECT gen_random_uuid(), t.id, s.name, s.category, s.built_in, s.takes_payment, s.position,
       FALSE, NOW(), '00000000-0000-0000-0000-000000000000',
       NOW(), '00000000-0000-0000-0000-000000000000'
FROM tenant t CROSS JOIN old_status s;

ALTER TABLE lead ADD COLUMN status_id UUID REFERENCES lead_status (id);
UPDATE lead l SET status_id = ls.id
FROM old_status s JOIN lead_status ls ON ls.name = s.name
WHERE l.status = s.old AND ls.tenant_id = l.tenant_id;
-- Fails, and rolls everything back, if any lead was left without a status.
ALTER TABLE lead ALTER COLUMN status_id SET NOT NULL;

ALTER TABLE lead_activity ADD COLUMN status_id UUID REFERENCES lead_status (id);
UPDATE lead_activity a SET status_id = ls.id
FROM old_status s JOIN lead_status ls ON ls.name = s.name
WHERE a.status = s.old AND ls.tenant_id = a.tenant_id;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM lead_activity WHERE status IS NOT NULL AND status_id IS NULL) THEN
        RAISE EXCEPTION 'Some lead history could not be matched to a status';
    END IF;
END $$;

DROP INDEX idx_lead_status;
ALTER TABLE lead DROP COLUMN status;
ALTER TABLE lead_activity DROP COLUMN status;
CREATE INDEX idx_lead_status ON lead (tenant_id, status_id);
