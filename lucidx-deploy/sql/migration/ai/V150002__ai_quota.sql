CREATE TABLE IF NOT EXISTS lx_ai_quota_usage (
    tenant_id BIGINT NOT NULL,
    period_start TIMESTAMPTZ NOT NULL,
    run_count BIGINT NOT NULL DEFAULT 0,
    input_tokens BIGINT NOT NULL DEFAULT 0,
    output_tokens BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, period_start)
);
