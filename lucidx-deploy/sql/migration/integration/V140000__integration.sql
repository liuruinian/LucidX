-- 授权固定到绑定、用户和绑定版本。换密、解绑或禁用后旧授权失效。
CREATE TABLE lx_integration_grant (
  id BIGINT PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  owner_user_id BIGINT NOT NULL,
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  bind_id BIGINT NOT NULL,
  bound_user_id BIGINT NOT NULL,
  bind_version BIGINT NOT NULL,
  label VARCHAR(48) NOT NULL,
  channel VARCHAR(16) NOT NULL,
  delivery_id UUID NOT NULL,
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (tenant_id, bind_id),
  UNIQUE (tenant_id, delivery_id)
);

CREATE INDEX idx_integration_grant_owner ON lx_integration_grant (tenant_id, owner_user_id, id DESC);
