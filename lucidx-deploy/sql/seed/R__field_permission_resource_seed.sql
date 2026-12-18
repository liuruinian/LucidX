-- A3：字段读取和修改独立授权，缺省隐藏。写时展开的存量角色不自动继承新增按钮。
INSERT INTO lx_sys_resource(id, parent_id, resource_type, scope, resource_code, resource_name, perms, route_path, component, icon, sort_no,
                            visible, http_method, api_pattern)
VALUES (1206, 1200, 'BUTTON', 'T', 'system:user:field:email:masked', '查看脱敏邮箱', 'system:user:field:email:masked', NULL, NULL, NULL, 60,
        TRUE, NULL, NULL),
       (1207, 1200, 'BUTTON', 'T', 'system:user:field:email:raw', '查看邮箱原文', 'system:user:field:email:raw', NULL, NULL, NULL, 70, TRUE,
        NULL, NULL),
       (1208, 1200, 'BUTTON', 'T', 'system:user:field:email:write', '修改邮箱', 'system:user:field:email:write', NULL, NULL, NULL, 80, TRUE,
        NULL, NULL),
       (1209, 1200, 'BUTTON', 'T', 'system:user:field:mobile:masked', '查看脱敏手机号', 'system:user:field:mobile:masked', NULL, NULL, NULL,
        90, TRUE, NULL, NULL),
       (1210, 1200, 'BUTTON', 'T', 'system:user:field:mobile:raw', '查看手机号原文', 'system:user:field:mobile:raw', NULL, NULL, NULL, 100,
        TRUE, NULL, NULL),
       (1211, 1200, 'BUTTON', 'T', 'system:user:field:mobile:write', '修改手机号', 'system:user:field:mobile:write', NULL, NULL, NULL, 110,
        TRUE, NULL, NULL),
       (1212, 1200, 'BUTTON', 'T', 'system:user:export', '导出用户', 'system:user:export', NULL, NULL, NULL, 120, TRUE, NULL, NULL),
       (1920, 1200, 'API', 'T', 'system:user:api:export', '导出用户接口', 'system:user:export', NULL, NULL, NULL, 110, TRUE, 'GET',
        '/system/user/export'),
       (1921, 1200, 'API', 'T', 'system:user:api:field-policy', '用户字段权限状态', 'system:user:list', NULL, NULL, NULL, 120, TRUE, 'GET',
        '/system/user/field-policy')
ON CONFLICT DO NOTHING;

-- 仅为既有平台管理员显式补权；企业权限池和角色需管理员重新配置。
WITH changed_roles AS (
  INSERT INTO lx_sys_role_resource (role_id, resource_id)
    SELECT r.id, res.id
    FROM lx_sys_role r
           JOIN lx_sys_tenant t ON t.id = r.tenant_id
           CROSS JOIN lx_sys_resource res
    WHERE r.role_code = 'ROLE_ADMIN'
      AND t.tenant_type = 'PLATFORM'
      AND (res.id BETWEEN 1206 AND 1212 OR res.id IN (1920, 1921))
    ON CONFLICT DO NOTHING RETURNING role_id)
UPDATE lx_sys_tenant t
SET session_version=session_version + 1
WHERE EXISTS(SELECT 1
             FROM lx_sys_role r
                    JOIN changed_roles c ON c.role_id = r.id
             WHERE r.tenant_id = t.id);
