-- A service becomes one piece of work, and a plan an ordered list of services.
-- Payments already made keep their own copy of what was sold, so they are not touched.

ALTER TABLE service
    ADD COLUMN type VARCHAR(20) NOT NULL DEFAULT 'GENERAL'
        CHECK (type IN ('TEXT', 'IMAGE', 'VIDEO', 'WEBSITE', 'AD_CAMPAIGN', 'GENERAL')),
    ADD COLUMN prompt VARCHAR(4000),
    ADD COLUMN instructions VARCHAR(1000),
    ADD COLUMN before_payment BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE service ALTER COLUMN steps SET DEFAULT '[]';

CREATE TABLE plan_service (
    plan_id UUID NOT NULL REFERENCES billing_plan (id) ON DELETE CASCADE,
    service_id UUID NOT NULL REFERENCES service (id),
    position INT NOT NULL,
    PRIMARY KEY (plan_id, position)
);
CREATE INDEX idx_plan_service_service ON plan_service (service_id);

-- Each step of a service with several steps becomes its own service, in the same order in each
-- plan that sold it.
DO $$
DECLARE
    old RECORD;
    part RECORD;
    new_id UUID;
    new_name TEXT;
    attempt INT;
BEGIN
    FOR old IN SELECT * FROM service WHERE jsonb_array_length(steps) > 1 ORDER BY tenant_id, name
    LOOP
        FOR part IN
            SELECT step, (n - 1)::int AS position
            FROM jsonb_array_elements(old.steps) WITH ORDINALITY AS x (step, n)
        LOOP
            new_id := gen_random_uuid();
            new_name := part.step ->> 'title';
            attempt := 1;
            -- Names are unique in a business, so a repeated step title gets the old name too.
            WHILE EXISTS (SELECT 1 FROM service
                          WHERE tenant_id = old.tenant_id AND lower(name) = lower(new_name))
            LOOP
                attempt := attempt + 1;
                new_name := left(old.name || ' - ' || (part.step ->> 'title'), 95)
                    || CASE WHEN attempt > 2 THEN ' ' || (attempt - 1) ELSE '' END;
            END LOOP;
            INSERT INTO service (id, tenant_id, name, instructions,
                                 created_at, created_by, updated_at, updated_by)
            VALUES (new_id, old.tenant_id, new_name, part.step ->> 'details',
                    old.created_at, old.created_by, old.updated_at, old.updated_by);
            INSERT INTO plan_service (plan_id, service_id, position)
            SELECT id, new_id, part.position FROM billing_plan WHERE service_id = old.id;
        END LOOP;
        UPDATE billing_plan SET service_id = NULL WHERE service_id = old.id;
        DELETE FROM service WHERE id = old.id;
    END LOOP;
END $$;

UPDATE service SET instructions = steps -> 0 ->> 'details' WHERE jsonb_array_length(steps) = 1;

INSERT INTO plan_service (plan_id, service_id, position)
SELECT id, service_id, 0 FROM billing_plan WHERE service_id IS NOT NULL;

ALTER TABLE billing_plan DROP COLUMN service_id;
ALTER TABLE service DROP COLUMN steps;
