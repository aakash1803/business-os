-- The code seeded by V10 had no expiry or limit and exists in every environment.
-- Businesses it already activated stay active. Add new codes directly in the database.
UPDATE referral_code SET active = FALSE WHERE code = 'DEVTRIQ18';
