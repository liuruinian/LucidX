ALTER TABLE lx_ai_run_outbox
    ADD COLUMN IF NOT EXISTS claimed_by VARCHAR(120),
    ADD COLUMN IF NOT EXISTS claimed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS heartbeat_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS dead_letter_reason VARCHAR(2048);

ALTER TABLE lx_ai_run_outbox DROP CONSTRAINT IF EXISTS lx_ai_run_outbox_status_check;
ALTER TABLE lx_ai_run_outbox ADD CONSTRAINT lx_ai_run_outbox_status_check
    CHECK (status IN ('PENDING','SENT','ACKED','FAILED','DEAD'));
