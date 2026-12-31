-- The owner arranges task types; until then they keep the alphabetical order they had.
ALTER TABLE task_type ADD COLUMN position INTEGER NOT NULL DEFAULT 0;

UPDATE task_type t SET position = ordered.position
FROM (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY tenant_id ORDER BY LOWER(title)) - 1 AS position
    FROM task_type
) AS ordered
WHERE t.id = ordered.id;
