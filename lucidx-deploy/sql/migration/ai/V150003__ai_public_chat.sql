ALTER TABLE lx_ai_session_message
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(128);

CREATE UNIQUE INDEX IF NOT EXISTS ux_lx_ai_message_idempotency
    ON lx_ai_session_message (tenant_id, session_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
