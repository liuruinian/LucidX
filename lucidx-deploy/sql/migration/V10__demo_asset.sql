-- lucidx-codegen:v1 system:asset
CREATE TABLE lx_demo_asset (
  id BIGINT PRIMARY KEY,
  tenant_id BIGINT NOT NULL,
  owner_user_id BIGINT NOT NULL,
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  code VARCHAR(64) NOT NULL,
  name VARCHAR(128) NOT NULL,
  quantity INTEGER NOT NULL,
  enabled BOOLEAN NOT NULL,
  email VARCHAR(160),
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT uk_lx_demo_asset_code UNIQUE (tenant_id, code)
);

CREATE INDEX idx_lx_demo_asset_page ON lx_demo_asset (tenant_id, id DESC);
CREATE INDEX idx_lx_demo_asset_user ON lx_demo_asset (tenant_id, owner_user_id, id DESC);
CREATE INDEX idx_lx_demo_asset_dept ON lx_demo_asset (tenant_id, owner_dept_id, id DESC);
CREATE INDEX idx_lx_demo_asset_org ON lx_demo_asset (tenant_id, owner_org_id, id DESC);
