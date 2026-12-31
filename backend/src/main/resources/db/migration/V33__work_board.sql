-- Work is a card on a shared board. It can exist before the client has paid.

ALTER TABLE service ADD COLUMN price NUMERIC(10, 2) CHECK (price >= 0);

ALTER TABLE job
    ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'TODO'
        CHECK (status IN ('TODO', 'IN_PROGRESS', 'REVIEW', 'RUNNING', 'DONE', 'CANCELLED')),
    ADD COLUMN assignee_membership_id UUID REFERENCES tenant_membership (id) ON DELETE SET NULL,
    -- What was agreed when the work was generated, and for how much. Older work has neither.
    ADD COLUMN terms JSONB,
    ADD COLUMN agreed_amount NUMERIC(12, 2);

UPDATE job j SET assignee_membership_id = l.assigned_membership_id
FROM lead l WHERE l.id = j.lead_id;
UPDATE job j SET status = 'DONE'
WHERE j.payment_id IS NOT NULL
  AND EXISTS (SELECT 1 FROM job_step s WHERE s.job_id = j.id)
  AND NOT EXISTS (
      SELECT 1 FROM job_step s LEFT JOIN task t ON t.id = s.task_id
      WHERE s.job_id = j.id AND s.completed_at IS NULL
        AND (t.id IS NULL OR t.status <> 'DONE'));

-- A cancelled card does not stop new work for the same client.
DROP INDEX uk_job_unpaid_lead;
CREATE UNIQUE INDEX uk_job_unpaid_lead ON job (lead_id)
    WHERE payment_id IS NULL AND status <> 'CANCELLED';

CREATE TABLE job_event (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    job_id UUID NOT NULL REFERENCES job (id) ON DELETE CASCADE,
    text VARCHAR(300) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);
CREATE INDEX idx_job_event_job ON job_event (job_id, created_at);
