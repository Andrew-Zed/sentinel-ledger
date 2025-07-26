ALTER TABLE outbox_events
    ADD COLUMN IF NOT EXISTS status VARCHAR(20);

UPDATE outbox_events
SET status = CASE
    WHEN published_at IS NOT NULL THEN 'PUBLISHED'
    ELSE 'PENDING'
END
WHERE status IS NULL;

ALTER TABLE outbox_events
    ALTER COLUMN status SET NOT NULL,
    ALTER COLUMN status SET DEFAULT 'PENDING';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conrelid = 'outbox_events'::regclass
          AND conname = 'outbox_events_status_check'
    ) THEN
        ALTER TABLE outbox_events
            ADD CONSTRAINT outbox_events_status_check
            CHECK (status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'FAILED'));
    END IF;
END
$$;

ALTER TABLE outbox_events
    ADD COLUMN IF NOT EXISTS attempt_count INT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    ADD COLUMN IF NOT EXISTS last_attempt_at TIMESTAMPTZ;

CREATE INDEX idx_outbox_retry
    ON outbox_events(status, next_attempt_at, created_at);
