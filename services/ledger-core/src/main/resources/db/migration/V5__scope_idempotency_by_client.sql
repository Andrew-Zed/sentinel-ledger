ALTER TABLE idempotency_keys
    ADD COLUMN IF NOT EXISTS client_id VARCHAR(64);

UPDATE idempotency_keys
SET client_id = 'default'
WHERE client_id IS NULL;

ALTER TABLE idempotency_keys
    ALTER COLUMN client_id SET NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.table_constraints tc
        JOIN information_schema.key_column_usage kcu
          ON tc.constraint_name = kcu.constraint_name
         AND tc.table_schema = kcu.table_schema
        WHERE tc.table_schema = 'public'
          AND tc.table_name = 'idempotency_keys'
          AND tc.constraint_type = 'PRIMARY KEY'
          AND kcu.column_name = 'client_id'
    ) THEN
        ALTER TABLE idempotency_keys DROP CONSTRAINT IF EXISTS idempotency_keys_pkey;
        ALTER TABLE idempotency_keys
            ADD PRIMARY KEY (client_id, idempotency_key);
    END IF;
END
$$;
