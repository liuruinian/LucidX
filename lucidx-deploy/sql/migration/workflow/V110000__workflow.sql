CREATE TABLE lx_workflow_design (
  id BIGINT PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  owner_user_id BIGINT NOT NULL,
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  name VARCHAR(60) NOT NULL,
  definition_id VARCHAR(128) NOT NULL,
  step_count INTEGER NOT NULL CHECK (step_count BETWEEN 1 AND 12),
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (tenant_id, definition_id)
);

CREATE INDEX idx_lx_workflow_design ON lx_workflow_design (tenant_id, id DESC);
