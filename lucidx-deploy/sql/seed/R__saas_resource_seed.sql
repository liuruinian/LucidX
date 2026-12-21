-- 仅注册资源，授权由管理员审核后单独执行。
INSERT INTO lx_sys_resource (
  id, parent_id, resource_type, scope, resource_code, resource_name, perms,
  route_path, component, sort_no, visible, http_method, api_pattern
)
SELECT incoming.*
FROM (VALUES
  -- 开通单独授权，避免选中系统目录或租户菜单时自动得到创建管理员的权限。
  (3600, 0, 'DIR', 'P', 'platform:delivery', '平台交付', NULL,
    NULL, NULL, 200, FALSE, NULL, NULL),
  (3601, 3600, 'MENU', 'P', 'platform:delivery:tenant', '租户交付授权', NULL,
    NULL, NULL, 10, FALSE, NULL, NULL),
  (3610, 3601, 'BUTTON', 'P', 'system:tenant:provision', '开通租户',
    'system:tenant:provision', NULL, NULL, 50, TRUE, NULL, NULL),
  (3611, 3601, 'API', 'P', 'system:tenant:api:provision', '开通租户接口',
    'system:tenant:provision', NULL, NULL, 120, TRUE, 'POST', '/system/tenant/provision'),
  (3400, 1000, 'MENU', 'T', 'system:file:list', '文件管理',
    'system:file:list', '/system/file', 'system/file/index', 140, TRUE, NULL, NULL),
  (3401, 3400, 'BUTTON', 'T', 'system:file:upload', '上传文件',
    'system:file:upload', NULL, NULL, 10, TRUE, NULL, NULL),
  (3402, 3400, 'BUTTON', 'T', 'system:file:download', '下载文件',
    'system:file:download', NULL, NULL, 20, TRUE, NULL, NULL),
  (3403, 3400, 'BUTTON', 'T', 'system:file:delete', '删除文件',
    'system:file:delete', NULL, NULL, 30, TRUE, NULL, NULL),
  (3410, 3400, 'API', 'T', 'system:file:api:page', '文件分页接口',
    'system:file:list', NULL, NULL, 40, TRUE, 'GET', '/system/file/page'),
  (3411, 3400, 'API', 'T', 'system:file:api:upload', '文件上传接口',
    'system:file:upload', NULL, NULL, 50, TRUE, 'POST', '/system/file'),
  (3412, 3400, 'API', 'T', 'system:file:api:download', '文件下载接口',
    'system:file:download', NULL, NULL, 60, TRUE, 'GET', '/system/file/{id}/download'),
  (3413, 3400, 'API', 'T', 'system:file:api:delete', '文件删除接口',
    'system:file:delete', NULL, NULL, 70, TRUE, 'DELETE', '/system/file/{id}'),
  (3500, 1000, 'MENU', 'T', 'system:notification:list', '消息中心',
    'system:notification:list', '/system/notification', 'system/notification/index', 150, TRUE, NULL, NULL),
  (3501, 3500, 'BUTTON', 'T', 'system:notification:read', '标为已读',
    'system:notification:read', NULL, NULL, 10, TRUE, NULL, NULL),
  (3510, 3500, 'API', 'T', 'system:notification:api:page', '收件箱分页接口',
    'system:notification:list', NULL, NULL, 20, TRUE, 'GET', '/system/notification/page'),
  (3511, 3500, 'API', 'T', 'system:notification:api:read', '标为已读接口',
    'system:notification:read', NULL, NULL, 30, TRUE, 'PUT', '/system/notification/{id}/read')
) AS incoming (
  id, parent_id, resource_type, scope, resource_code, resource_name, perms,
  route_path, component, sort_no, visible, http_method, api_pattern
)
WHERE NOT EXISTS (
  SELECT 1 FROM lx_sys_resource AS current_resource
  WHERE current_resource.id = incoming.id
    AND current_resource.resource_code = incoming.resource_code
    AND current_resource.perms IS NOT DISTINCT FROM incoming.perms
    AND current_resource.scope = incoming.scope
    AND current_resource.parent_id = incoming.parent_id
    AND current_resource.visible = incoming.visible
    AND current_resource.resource_type = incoming.resource_type
    AND current_resource.route_path IS NOT DISTINCT FROM incoming.route_path
    AND current_resource.component IS NOT DISTINCT FROM incoming.component
    AND current_resource.http_method IS NOT DISTINCT FROM incoming.http_method
    AND current_resource.api_pattern IS NOT DISTINCT FROM incoming.api_pattern
);
