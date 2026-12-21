CREATE TABLE lx_file_object (
  id BIGINT PRIMARY KEY,
  tenant_id BIGINT NOT NULL CHECK (tenant_id > 0),
  owner_user_id BIGINT NOT NULL CHECK (owner_user_id > 0),
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  object_key VARCHAR(64) NOT NULL UNIQUE,
  file_name VARCHAR(180) NOT NULL,
  media_type VARCHAR(100) NOT NULL,
  byte_size BIGINT NOT NULL CHECK (byte_size > 0),
  sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CHECK (object_key ~ ('^' || tenant_id::text || '/[0-9a-f]{32}$'))
);

CREATE INDEX idx_file_object_owner ON lx_file_object (tenant_id, owner_user_id, id DESC);
CREATE INDEX idx_file_object_dept ON lx_file_object (tenant_id, owner_dept_id, id DESC);
CREATE INDEX idx_file_object_org ON lx_file_object (tenant_id, owner_org_id, id DESC);

-- 先登记上传意图，确认元数据和成功审计时一并撤销。物理删除失败保留任务供重试。
CREATE TABLE lx_file_cleanup (
  tenant_id BIGINT NOT NULL CHECK (tenant_id > 0),
  owner_user_id BIGINT NOT NULL CHECK (owner_user_id > 0),
  owner_dept_id BIGINT,
  owner_org_id BIGINT,
  object_key VARCHAR(64) NOT NULL,
  available_at TIMESTAMPTZ NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
  created_by VARCHAR(64) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_by VARCHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (tenant_id, object_key),
  CHECK (object_key ~ ('^' || tenant_id::text || '/[0-9a-f]{32}$'))
);

CREATE INDEX idx_file_cleanup_due ON lx_file_cleanup (available_at, tenant_id, object_key);
