-- 角色 CUSTOM 目录端点复用角色查看权限，不增加浏览器自报范围的接口。
INSERT INTO lx_sys_resource(id, parent_id, resource_type, scope, resource_code, resource_name, perms, route_path, component, icon, sort_no,
                            visible, http_method, api_pattern)
VALUES (1827, 1300, 'API', 'T', 'system:role:api:scope-options', '角色数据范围目录', 'system:role:list', NULL, NULL, NULL, 80, TRUE, 'GET',
        '/system/role/scope-options')
ON CONFLICT DO NOTHING;
-- 新资源只显式授予既有平台管理员，企业权限池与角色仍由管理员配置。
WITH changed_roles AS (
  INSERT INTO lx_sys_role_resource (role_id, resource_id)
    SELECT r.id, 1827
    FROM lx_sys_role r
           JOIN lx_sys_tenant t ON t.id = r.tenant_id
    WHERE r.role_code = 'ROLE_ADMIN'
      AND t.tenant_type = 'PLATFORM'
    ON CONFLICT DO NOTHING RETURNING role_id)
UPDATE lx_sys_tenant t
SET session_version=session_version + 1
WHERE EXISTS (SELECT 1
              FROM lx_sys_role r
                     JOIN changed_roles c ON c.role_id = r.id
              WHERE r.tenant_id = t.id);
