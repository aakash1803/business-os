-- Details collected from the owner when a business is created. Only the last four digits of an
-- Aadhaar number are kept.
ALTER TABLE tenant_profile
    ADD COLUMN owner_name VARCHAR(255),
    ADD COLUMN gst_number VARCHAR(15),
    ADD COLUMN pan_number VARCHAR(10),
    ADD COLUMN aadhaar_last4 VARCHAR(4);
