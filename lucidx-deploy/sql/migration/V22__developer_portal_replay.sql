-- 只保存 HMAC 签名的规范化 SHA-256 摘要；主键冲突即跨实例原子判定重放。
CREATE TABLE lx_sys_developer_replay (
  replay_key CHAR(64)   PRIMARY KEY CHECK (replay_key ~ '^[0-9a-f]{64}$'),
  expires_at TIMESTAMPTZ NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_lx_developer_replay_expiry
  ON lx_sys_developer_replay (expires_at);

COMMENT ON TABLE lx_sys_developer_replay IS 'OpenAPI 开发者门户跨实例签名重放去重；不保存原始签名或 Secret';
