-- Prompts the owner writes once and the team adds to what they send to an AI model.

CREATE TABLE prompt_template (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenant (id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL,
    kind VARCHAR(10) NOT NULL CHECK (kind IN ('TEXT', 'IMAGE', 'VIDEO', 'ANY')),
    body VARCHAR(4000) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL
);
CREATE INDEX idx_prompt_template_tenant ON prompt_template (tenant_id, name);
