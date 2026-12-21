CREATE TABLE lx_report_design (
  id BIGINT PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  owner_user_id BIGINT NOT NULL,
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  title VARCHAR(60) NOT NULL,
  layout VARCHAR(2048) NOT NULL,
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE lx_report_entry (
  id BIGINT PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  owner_user_id BIGINT NOT NULL,
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  reference VARCHAR(32) NOT NULL,
  category VARCHAR(32) NOT NULL,
  booked_on DATE NOT NULL,
  amount NUMERIC(14, 2) NOT NULL,
  email VARCHAR(160),
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE (tenant_id, reference)
);

CREATE INDEX idx_lx_report_design ON lx_report_design (tenant_id, id DESC);
CREATE INDEX idx_lx_report_period ON lx_report_entry (tenant_id, booked_on, id);
CREATE INDEX idx_lx_report_owner ON lx_report_entry (tenant_id, owner_user_id, booked_on, id);
