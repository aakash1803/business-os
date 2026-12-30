-- How the client says they paid, and who accepted or refused it. Older payments have neither.
ALTER TABLE lead_payment
    ADD COLUMN reference VARCHAR(100),
    ADD COLUMN decided_by UUID;
