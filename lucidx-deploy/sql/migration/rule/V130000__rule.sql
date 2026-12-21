CREATE TABLE lx_rule_program (
  id BIGINT PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  owner_user_id BIGINT NOT NULL,
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  name VARCHAR(60) NOT NULL,
  source VARCHAR(4096) NOT NULL,
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_lx_rule_program ON lx_rule_program (tenant_id, id DESC);
