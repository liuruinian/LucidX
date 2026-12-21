-- 不移动或删除历史。死信仍在原 outbox，保留原始行、租户和全局唯一 event_id。
ALTER TABLE lx_sys_audit_outbox
  ADD COLUMN dead_at TIMESTAMPTZ,
  ADD COLUMN failure_code VARCHAR(16),
  ADD CONSTRAINT ck_lx_audit_failure CHECK (
    (dead_at IS NULL AND failure_code IS NULL)
    OR (dead_at IS NOT NULL AND failure_code IS NOT NULL AND failure_code IN ('INVALID', 'CONFLICT'))
  );

CREATE INDEX idx_lx_audit_collect ON lx_sys_audit_outbox (created_at, event_id)
  WHERE dead_at IS NULL;
CREATE INDEX idx_lx_audit_dead ON lx_sys_audit_outbox (dead_at) WHERE dead_at IS NOT NULL;
CREATE INDEX idx_lx_audit_tenant_seek ON lx_sys_audit_event (tenant_id, occurred_at DESC, event_id DESC);
CREATE INDEX idx_lx_audit_seek ON lx_sys_audit_event (occurred_at DESC, event_id DESC);
CREATE INDEX idx_lx_audit_tenant_operation_seek
  ON lx_sys_audit_event (tenant_id, operation, occurred_at DESC, event_id DESC);
