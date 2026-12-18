-- 组织目录及用户归属；只追加迁移，不为存量用户合成组织或授予角色。
CREATE TABLE lx_sys_organization
(
  id                BIGINT PRIMARY KEY,
  tenant_id         BIGINT       NOT NULL,
  organization_code VARCHAR(64)  NOT NULL,
  organization_name VARCHAR(128) NOT NULL,
  sort_no           INTEGER      NOT NULL DEFAULT 0,
  status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
  created_by        VARCHAR(64),
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_by        VARCHAR(64),
  updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_lx_organization_tenant_id UNIQUE (tenant_id, id),
  CONSTRAINT fk_lx_organization_tenant FOREIGN KEY (tenant_id) REFERENCES lx_sys_tenant (id)
);
CREATE UNIQUE INDEX uk_lx_organization_code ON lx_sys_organization (tenant_id, lower(organization_code));

CREATE TABLE lx_sys_department
(
  id              BIGINT PRIMARY KEY,
  tenant_id       BIGINT       NOT NULL,
  organization_id BIGINT       NOT NULL,
  parent_id       BIGINT       NOT NULL DEFAULT 0 CHECK (parent_id >= 0 AND parent_id <> id),
  department_code VARCHAR(64)  NOT NULL,
  department_name VARCHAR(128) NOT NULL,
  sort_no         INTEGER      NOT NULL DEFAULT 0,
  status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
  created_by      VARCHAR(64),
  created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_by      VARCHAR(64),
  updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_lx_department_tenant_id UNIQUE (tenant_id, id),
  CONSTRAINT fk_lx_department_organization FOREIGN KEY (tenant_id, organization_id)
    REFERENCES lx_sys_organization (tenant_id, id)
);
CREATE UNIQUE INDEX uk_lx_department_code ON lx_sys_department (tenant_id, organization_id, lower(department_code));
CREATE INDEX idx_lx_department_parent ON lx_sys_department (tenant_id, organization_id, parent_id, sort_no);

CREATE TABLE lx_sys_post
(
  id              BIGINT PRIMARY KEY,
  tenant_id       BIGINT       NOT NULL,
  organization_id BIGINT       NOT NULL,
  post_code       VARCHAR(64)  NOT NULL,
  post_name       VARCHAR(128) NOT NULL,
  sort_no         INTEGER      NOT NULL DEFAULT 0,
  status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'DISABLED')),
  created_by      VARCHAR(64),
  created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_by      VARCHAR(64),
  updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uk_lx_post_tenant_id UNIQUE (tenant_id, id),
  CONSTRAINT fk_lx_post_organization FOREIGN KEY (tenant_id, organization_id)
    REFERENCES lx_sys_organization (tenant_id, id)
);
CREATE UNIQUE INDEX uk_lx_post_code ON lx_sys_post (tenant_id, organization_id, lower(post_code));

-- 保留既有用户主键，仅增加复合唯一键以支撑跨租户外键校验。
CREATE UNIQUE INDEX uk_lx_user_tenant_id ON lx_sys_user (tenant_id, id);
CREATE TABLE lx_sys_user_department
(
  tenant_id     BIGINT  NOT NULL,
  user_id       BIGINT  NOT NULL,
  department_id BIGINT  NOT NULL,
  is_primary    BOOLEAN NOT NULL DEFAULT FALSE,
  PRIMARY KEY (user_id, department_id),
  CONSTRAINT fk_lx_user_department_user FOREIGN KEY (tenant_id, user_id)
    REFERENCES lx_sys_user (tenant_id, id) ON DELETE CASCADE,
  CONSTRAINT fk_lx_user_department_department FOREIGN KEY (tenant_id, department_id)
    REFERENCES lx_sys_department (tenant_id, id)
);
CREATE UNIQUE INDEX uk_lx_user_primary_department ON lx_sys_user_department (user_id) WHERE is_primary;
CREATE INDEX idx_lx_user_department_reference ON lx_sys_user_department (tenant_id, department_id);

CREATE TABLE lx_sys_user_post
(
  tenant_id BIGINT NOT NULL,
  user_id   BIGINT NOT NULL,
  post_id   BIGINT NOT NULL,
  PRIMARY KEY (user_id, post_id),
  CONSTRAINT fk_lx_user_post_user FOREIGN KEY (tenant_id, user_id)
    REFERENCES lx_sys_user (tenant_id, id) ON DELETE CASCADE,
  CONSTRAINT fk_lx_user_post_post FOREIGN KEY (tenant_id, post_id)
    REFERENCES lx_sys_post (tenant_id, id)
);
CREATE INDEX idx_lx_user_post_reference ON lx_sys_user_post (tenant_id, post_id);
