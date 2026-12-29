CREATE TABLE IF NOT EXISTS lx_ai_session_message (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    session_id UUID NOT NULL,
    role VARCHAR(16) NOT NULL CHECK (role IN ('USER','ASSISTANT','TOOL','SYSTEM')),
    content TEXT NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING','STREAMING','COMPLETED','ABORTED','FAILED')),
    run_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, session_id) REFERENCES lx_ai_session(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS lx_ai_session_event (
    event_id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    session_id UUID NOT NULL,
    message_id UUID NOT NULL,
    run_id UUID NOT NULL,
    sequence BIGINT NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, run_id, sequence),
    FOREIGN KEY (tenant_id, session_id) REFERENCES lx_ai_session(tenant_id, id) ON DELETE CASCADE,
    FOREIGN KEY (tenant_id, message_id) REFERENCES lx_ai_session_message(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS lx_ai_memory (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    agent_id UUID NOT NULL,
    visitor_id UUID NOT NULL,
    markdown TEXT NOT NULL DEFAULT '',
    last_msg_id UUID,
    expires_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, agent_id, visitor_id),
    FOREIGN KEY (tenant_id, agent_id) REFERENCES lx_ai_agent(tenant_id, id) ON DELETE CASCADE,
    FOREIGN KEY (tenant_id, visitor_id) REFERENCES lx_ai_visitor(tenant_id, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS lx_ai_run_outbox (
    id UUID PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    run_id UUID NOT NULL,
    session_id UUID NOT NULL,
    message_id UUID NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING','SENT','ACKED','FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (tenant_id, run_id)
);

CREATE INDEX IF NOT EXISTS idx_lx_ai_outbox_pending ON lx_ai_run_outbox (status, next_attempt_at);
