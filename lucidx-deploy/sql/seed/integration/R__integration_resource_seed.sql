-- lucidx-resources 140000 140099
-- 仅注册资源，授权由管理员审核后单独执行。
INSERT INTO lx_sys_resource (
  id, parent_id, resource_type, scope, resource_code, resource_name, perms,
  route_path, component, sort_no, visible, http_method, api_pattern
)
SELECT incoming.*
FROM (VALUES
  (140000, 0, 'DIR', 'T', 'extension:integration', '集成管理', NULL,
    NULL, NULL, 140, TRUE, NULL, NULL),
  (140001, 140000, 'MENU', 'T', 'system:integration:list', '集成管理', 'system:integration:list',
    '/system/integration', 'system/integration/index', 10, TRUE, NULL, NULL),
  (140002, 140001, 'BUTTON', 'T', 'system:integration:connect', '授予状态查询',
    'system:integration:connect', NULL, NULL, 20, TRUE, NULL, NULL),
  (140003, 140001, 'BUTTON', 'T', 'system:integration:revoke', '撤销状态查询',
    'system:integration:revoke', NULL, NULL, 30, TRUE, NULL, NULL),
  (140020, 140001, 'API', 'T', 'system:integration:api:list', '接入授权清单',
    'system:integration:list', NULL, NULL, 200, TRUE, 'GET', '/system/integration'),
  (140021, 140001, 'API', 'T', 'system:integration:api:connect', '新增接入授权',
    'system:integration:connect', NULL, NULL, 210, TRUE, 'POST', '/system/integration'),
  (140022, 140001, 'API', 'T', 'system:integration:api:revoke', '撤销接入授权',
    'system:integration:revoke', NULL, NULL, 220, TRUE, 'DELETE', '/system/integration/{id}')
) AS incoming (
  id, parent_id, resource_type, scope, resource_code, resource_name, perms,
  route_path, component, sort_no, visible, http_method, api_pattern
)
WHERE NOT EXISTS (
  SELECT 1 FROM lx_sys_resource AS current_resource
  WHERE current_resource.id = incoming.id
    AND current_resource.resource_code = incoming.resource_code
    AND current_resource.perms = incoming.perms
    AND current_resource.scope = incoming.scope
    AND current_resource.parent_id = incoming.parent_id
    AND current_resource.resource_type = incoming.resource_type
    AND current_resource.route_path IS NOT DISTINCT FROM incoming.route_path
    AND current_resource.component IS NOT DISTINCT FROM incoming.component
    AND current_resource.http_method IS NOT DISTINCT FROM incoming.http_method
    AND current_resource.api_pattern IS NOT DISTINCT FROM incoming.api_pattern
);
