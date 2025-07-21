-- Align the idempotency table with the ingest gateway JPA entity.
ALTER TABLE idempotency_keys
    ALTER COLUMN request_hash TYPE VARCHAR(64);

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'idempotency_keys'
          AND column_name = 'http_status'
    ) AND NOT EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'idempotency_keys'
          AND column_name = 'response_status'
    ) THEN
        ALTER TABLE idempotency_keys RENAME COLUMN http_status TO response_status;
    END IF;
END
$$;

ALTER TABLE idempotency_keys
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;

UPDATE idempotency_keys
SET updated_at = created_at
WHERE updated_at IS NULL;

ALTER TABLE idempotency_keys
    ALTER COLUMN updated_at SET DEFAULT NOW(),
    ALTER COLUMN updated_at SET NOT NULL;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'idempotency_keys'
          AND column_name = 'client_id'
    ) THEN
        ALTER TABLE idempotency_keys DROP CONSTRAINT IF EXISTS idempotency_keys_pkey;
        ALTER TABLE idempotency_keys DROP COLUMN client_id;
    END IF;

    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = 'idempotency_keys'::regclass
          AND contype = 'p'
          AND conname = 'idempotency_keys_pkey'
    ) THEN
        ALTER TABLE idempotency_keys ADD PRIMARY KEY (idempotency_key);
    END IF;
END
$$;
