-- 归档正文保留规范 JSON 文本，哈希按原始字节计算；不随查询事件保留期清理。
CREATE TABLE lx_sys_audit_archive_entry (
  chain_id     VARCHAR(64)  NOT NULL CHECK (chain_id ~ '^(tenant:[1-9][0-9]{0,18}|global)$'),
  sequence     BIGINT       NOT NULL CHECK (sequence > 0),
  event_id     UUID         NOT NULL UNIQUE,
  tenant_id    BIGINT       CHECK (tenant_id IS NULL OR tenant_id > 0),
  previous_hash CHAR(64)    NOT NULL CHECK (previous_hash ~ '^[0-9a-f]{64}$'),
  entry_hash   CHAR(64)     NOT NULL CHECK (entry_hash ~ '^[0-9a-f]{64}$'),
  event_json   TEXT         NOT NULL CHECK (octet_length(event_json) <= 8192),
  archived_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
  PRIMARY KEY (chain_id, sequence)
);

CREATE INDEX idx_lx_audit_archive_tenant
  ON lx_sys_audit_archive_entry (tenant_id, chain_id, sequence DESC);
CREATE INDEX idx_lx_audit_archive_event
  ON lx_sys_audit_archive_entry (event_id);

COMMENT ON TABLE lx_sys_audit_archive_entry IS '审计防篡改哈希链归档；与查询正文分离，独立保留和导出';
COMMENT ON COLUMN lx_sys_audit_archive_entry.event_json IS 'AuditJson.encode 产生的规范 JSON 文本，供独立验算';
