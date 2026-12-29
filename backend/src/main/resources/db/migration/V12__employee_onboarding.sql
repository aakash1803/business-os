-- Employees give their details before they can use a business. Current non-owner members have never
-- been asked, so they are asked on their next visit.
ALTER TABLE tenant_membership
    ADD COLUMN onboarding_pending BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN first_name VARCHAR(100),
    ADD COLUMN last_name VARCHAR(100),
    ADD COLUMN address VARCHAR(255),
    ADD COLUMN city VARCHAR(100),
    ADD COLUMN state VARCHAR(100),
    ADD COLUMN phone VARCHAR(10);

UPDATE tenant_membership SET onboarding_pending = TRUE WHERE role <> 'OWNER';
