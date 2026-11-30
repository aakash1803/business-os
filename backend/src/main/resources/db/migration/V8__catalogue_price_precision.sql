-- Expand catalogue_item.price_amount scale from NUMERIC(12, 2) to NUMERIC(13, 3)
-- to store 0-, 2-, and 3-decimal ISO-4217 currencies without rounding while keeping 10-digit integer capacity.

ALTER TABLE catalogue_item
    ALTER COLUMN price_amount TYPE NUMERIC(13, 3);
