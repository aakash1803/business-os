-- Task templates the owner defines, and the tasks given to employees from them or one by one.
CREATE TABLE task_type (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    title VARCHAR(100) NOT NULL,
    kind VARCHAR(32) NOT NULL CHECK (kind IN ('LEAD_CALLING', 'GENERAL')),
    fields JSONB NOT NULL,
    actions JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);
CREATE UNIQUE INDEX uk_task_type_title ON task_type (tenant_id, LOWER(title));

-- A task keeps its own copy of the template, so later edits do not change it.
CREATE TABLE task (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    membership_id UUID NOT NULL REFERENCES tenant_membership (id) ON DELETE CASCADE,
    task_type_id UUID REFERENCES task_type (id) ON DELETE SET NULL,
    kind VARCHAR(32) NOT NULL CHECK (kind IN ('LEAD_CALLING', 'GENERAL')),
    title VARCHAR(100) NOT NULL,
    details VARCHAR(2000),
    fields JSONB NOT NULL,
    actions JSONB NOT NULL,
    due_date DATE NOT NULL,
    position INTEGER NOT NULL,
    status VARCHAR(32) NOT NULL CHECK (status IN ('PENDING', 'DONE', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);
CREATE INDEX idx_task_member ON task (tenant_id, membership_id, due_date);

CREATE TABLE task_history (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    task_id UUID NOT NULL REFERENCES task (id) ON DELETE CASCADE,
    type VARCHAR(32) NOT NULL,
    text VARCHAR(2000),
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);
CREATE INDEX idx_task_history_task ON task_history (task_id, created_at);

-- Set when a calling task put the number on the list.
ALTER TABLE lead_task ADD COLUMN task_id UUID REFERENCES task (id) ON DELETE SET NULL;
CREATE INDEX idx_lead_task_task ON lead_task (task_id);
