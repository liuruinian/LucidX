-- tenant_id 和 owner_user_id 指开通方。结果只保存目标主键，口令和明文请求不进入幂等记录。
CREATE TABLE lx_tenant_provisioning (
  tenant_id BIGINT NOT NULL CHECK (tenant_id > 0),
  owner_user_id BIGINT NOT NULL CHECK (owner_user_id > 0),
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  request_id UUID NOT NULL,
  request_proof VARCHAR(128) NOT NULL,
  provisioned_tenant_id BIGINT NOT NULL UNIQUE,
  organization_id BIGINT NOT NULL,
  department_id BIGINT NOT NULL,
  administrator_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  package_id BIGINT NOT NULL,
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (tenant_id, request_id)
);

CREATE INDEX idx_provisioning_operator ON lx_tenant_provisioning (tenant_id, owner_user_id, created_at DESC);
