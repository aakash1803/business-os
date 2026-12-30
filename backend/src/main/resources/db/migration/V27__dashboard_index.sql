-- The dashboard reads recent activity of a whole business, and refreshes often.
CREATE INDEX idx_lead_activity_tenant ON lead_activity (tenant_id, type, created_at);
