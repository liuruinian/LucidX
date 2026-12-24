-- 主密钥轮换只保存密文修订，不参与 APISIX 同步租约或业务授权。
CREATE TABLE lx_sys_apikey_secret_revision
(
  id             BIGSERIAL PRIMARY KEY,
  bind_id        BIGINT      NOT NULL CHECK (bind_id > 0),
  tenant_id      BIGINT      NOT NULL CHECK (tenant_id > 0),
  old_cipher     TEXT        NOT NULL CHECK (old_cipher LIKE 'AK:%'),
  new_cipher     TEXT        NOT NULL CHECK (new_cipher LIKE 'AK:%'),
  old_digest     CHAR(64)    NOT NULL CHECK (old_digest ~ '^[0-9a-f]{64}$'),
  new_digest     CHAR(64)    NOT NULL CHECK (new_digest ~ '^[0-9a-f]{64}$'),
  created_by     VARCHAR(64) NOT NULL,
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  rolled_back_at TIMESTAMPTZ,
  rolled_back_by VARCHAR(64),
  CHECK ((rolled_back_at IS NULL) = (rolled_back_by IS NULL))
);

CREATE INDEX idx_apikey_secret_revision_bind
  ON lx_sys_apikey_secret_revision (bind_id, id DESC);
CREATE INDEX idx_apikey_secret_revision_tenant
  ON lx_sys_apikey_secret_revision (tenant_id, rolled_back_at, id DESC);
CREATE UNIQUE INDEX ux_apikey_secret_revision_active
  ON lx_sys_apikey_secret_revision (bind_id) WHERE rolled_back_at IS NULL;

COMMENT ON TABLE lx_sys_apikey_secret_revision IS 'API-Key 主密钥重加密修订与回退证据；不保存明文 Secret';
COMMENT ON COLUMN lx_sys_apikey_secret_revision.old_cipher IS '重加密前的 AES-GCM 密文';
COMMENT ON COLUMN lx_sys_apikey_secret_revision.new_cipher IS '重加密后的 AES-GCM 密文';
