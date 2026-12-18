-- 本地 outbox 与业务同事务；审计记录不外键关联可删除的业务对象或租户。
CREATE TABLE lx_sys_audit_outbox
(
  event_id    UUID PRIMARY KEY,
  tenant_id   BIGINT,
  event_json  JSONB       NOT NULL CHECK (event_json ->> 'source' = 'SYSTEM'),
  occurred_at TIMESTAMPTZ NOT NULL,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_lx_audit_outbox_pending ON lx_sys_audit_outbox (created_at, event_id);

-- 去重凭证与可检索内容分离。事件按期限清理后，旧事件重投仍只确认，不重新生成历史。
CREATE TABLE lx_sys_audit_receipt
(
  event_id    UUID PRIMARY KEY,
  tenant_id   BIGINT,
  source      VARCHAR(16) NOT NULL CHECK (source IN ('SYSTEM', 'AUTH', 'BFF')),
  digest      CHAR(64)    NOT NULL,
  received_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE lx_sys_audit_event
(
  event_id    UUID PRIMARY KEY,
  tenant_id   BIGINT,
  source      VARCHAR(16)  NOT NULL CHECK (source IN ('SYSTEM', 'AUTH', 'BFF')),
  operation   VARCHAR(128) NOT NULL,
  outcome     VARCHAR(16)  NOT NULL CHECK (outcome IN ('SUCCESS', 'FAILURE')),
  event_json  JSONB        NOT NULL,
  occurred_at TIMESTAMPTZ  NOT NULL,
  received_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_lx_audit_tenant_time ON lx_sys_audit_event (tenant_id, occurred_at DESC, event_id);
CREATE INDEX idx_lx_audit_operation_time ON lx_sys_audit_event (operation, occurred_at DESC);
CREATE INDEX idx_lx_audit_retention ON lx_sys_audit_event (received_at);
COMMENT ON TABLE lx_sys_audit_receipt IS '仅去重摘要，无凭据；不随事件保留期清理';
