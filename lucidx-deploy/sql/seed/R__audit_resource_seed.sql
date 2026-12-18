-- 审计目录独立授权，企业池与角色不自动继承。
INSERT INTO lx_sys_resource(id, parent_id, resource_type, scope, resource_code, resource_name, perms, route_path, component, icon, sort_no,
                            visible, http_method, api_pattern)
VALUES (3300, 1000, 'MENU', 'T', 'system:audit:list', '审计记录', 'system:audit:list', '/system/audit', 'system/audit/index', 'clipboard',
        130, TRUE, NULL, NULL),
       (3301, 3300, 'BUTTON', 'T', 'system:audit:export', '导出审计', 'system:audit:export', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
       (1930, 3300, 'API', 'T', 'system:audit:api:page', '审计分页', 'system:audit:list', NULL, NULL, NULL, 10, TRUE, 'GET',
        '/system/audit/page'),
       (1931, 3300, 'API', 'T', 'system:audit:api:get', '审计详情', 'system:audit:list', NULL, NULL, NULL, 20, TRUE, 'GET',
        '/system/audit/{id}'),
       (1932, 3300, 'API', 'T', 'system:audit:api:export', '审计导出', 'system:audit:export', NULL, NULL, NULL, 30, TRUE, 'GET',
        '/system/audit/export')
ON CONFLICT DO NOTHING;
WITH changed_roles AS (
  INSERT INTO lx_sys_role_resource (role_id, resource_id)
    SELECT r.id, res.id
    FROM lx_sys_role r
           JOIN lx_sys_tenant t ON t.id = r.tenant_id
           CROSS JOIN lx_sys_resource res
    WHERE r.role_code = 'ROLE_ADMIN'
      AND t.tenant_type = 'PLATFORM'
      AND res.id IN (3300, 3301, 1930, 1931, 1932)
    ON CONFLICT DO NOTHING RETURNING role_id)
UPDATE lx_sys_tenant t
SET session_version=session_version + 1
WHERE EXISTS(SELECT 1
             FROM lx_sys_role r
                    JOIN changed_roles c ON c.role_id = r.id
             WHERE r.tenant_id = t.id);
