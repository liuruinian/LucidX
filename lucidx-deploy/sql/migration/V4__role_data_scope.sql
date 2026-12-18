-- 角色 CUSTOM 仅保存同租户显式组织、部门集合；不保存或执行自定义 SQL。
ALTER TABLE lx_sys_role
  ADD CONSTRAINT ck_lx_role_data_scope CHECK (data_scope IN ('ALL', 'SELF', 'DEPT', 'DEPT_TREE', 'CUSTOM'));
CREATE UNIQUE INDEX uk_lx_role_tenant_id ON lx_sys_role (tenant_id, id);
CREATE TABLE lx_sys_role_scope_organization
(
  tenant_id       BIGINT NOT NULL,
  role_id         BIGINT NOT NULL,
  organization_id BIGINT NOT NULL,
  PRIMARY KEY (role_id, organization_id),
  FOREIGN KEY (tenant_id, role_id) REFERENCES lx_sys_role (tenant_id, id) ON DELETE CASCADE,
  FOREIGN KEY (tenant_id, organization_id) REFERENCES lx_sys_organization (tenant_id, id)
);
CREATE TABLE lx_sys_role_scope_department
(
  tenant_id     BIGINT NOT NULL,
  role_id       BIGINT NOT NULL,
  department_id BIGINT NOT NULL,
  PRIMARY KEY (role_id, department_id),
  FOREIGN KEY (tenant_id, role_id) REFERENCES lx_sys_role (tenant_id, id) ON DELETE CASCADE,
  FOREIGN KEY (tenant_id, department_id) REFERENCES lx_sys_department (tenant_id, id)
);
CREATE INDEX idx_lx_role_scope_org ON lx_sys_role_scope_organization (tenant_id, organization_id);
CREATE INDEX idx_lx_role_scope_dept ON lx_sys_role_scope_department (tenant_id, department_id);
COMMENT ON COLUMN lx_sys_role.data_scope IS '当前操作的 ALL / SELF / DEPT / DEPT_TREE / CUSTOM；ALL 不跨租户';
