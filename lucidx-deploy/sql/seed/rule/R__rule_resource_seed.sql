-- lucidx-resources 130000 130099
-- 仅注册资源，授权由管理员审核后单独执行。
INSERT INTO lx_sys_resource (
  id, parent_id, resource_type, scope, resource_code, resource_name, perms,
  route_path, component, sort_no, visible, http_method, api_pattern
)
SELECT incoming.*
FROM (VALUES
  (130000, 0, 'DIR', 'T', 'extension:rule', '规则编排', NULL,
    NULL, NULL, 130, TRUE, NULL, NULL),
  (130001, 130000, 'MENU', 'T', 'system:rule:list', '规则编排', 'system:rule:list',
    '/system/rule', 'system/rule/index', 10, TRUE, NULL, NULL),
  (130002, 130001, 'BUTTON', 'T', 'system:rule:design', '发布规则',
    'system:rule:design', NULL, NULL, 20, TRUE, NULL, NULL),
  (130003, 130001, 'BUTTON', 'T', 'system:rule:execute', '执行规则',
    'system:rule:execute', NULL, NULL, 30, TRUE, NULL, NULL),
  (130020, 130001, 'API', 'T', 'system:rule:api:list', '规则清单',
    'system:rule:list', NULL, NULL, 200, TRUE, 'GET', '/system/rule'),
  (130021, 130001, 'API', 'T', 'system:rule:api:publish', '发布规则',
    'system:rule:design', NULL, NULL, 210, TRUE, 'POST', '/system/rule'),
  (130022, 130001, 'API', 'T', 'system:rule:api:trial', '试算草稿',
    'system:rule:execute', NULL, NULL, 220, TRUE, 'POST', '/system/rule/trial'),
  (130023, 130001, 'API', 'T', 'system:rule:api:execute', '执行已发布规则',
    'system:rule:execute', NULL, NULL, 230, TRUE, 'POST', '/system/rule/{id}/evaluate')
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
