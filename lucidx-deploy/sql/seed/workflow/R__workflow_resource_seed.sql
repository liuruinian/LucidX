-- lucidx-resources 110000 110099
-- 仅注册资源，授权由管理员审核后单独执行。
INSERT INTO lx_sys_resource (
  id, parent_id, resource_type, scope, resource_code, resource_name, perms,
  route_path, component, sort_no, visible, http_method, api_pattern
)
SELECT incoming.*
FROM (VALUES
  (110000, 0, 'DIR', 'T', 'extension:workflow', '流程审批', NULL,
    NULL, NULL, 110, TRUE, NULL, NULL),
  (110001, 110000, 'MENU', 'T', 'system:workflow:list', '流程审批', 'system:workflow:list',
    '/system/workflow', 'system/workflow/index', 10, TRUE, NULL, NULL),
  (110002, 110001, 'BUTTON', 'T', 'system:workflow:design', '发布流程',
    'system:workflow:design', NULL, NULL, 20, TRUE, NULL, NULL),
  (110003, 110001, 'BUTTON', 'T', 'system:workflow:start', '发起申请',
    'system:workflow:start', NULL, NULL, 30, TRUE, NULL, NULL),
  (110004, 110001, 'BUTTON', 'T', 'system:workflow:decide', '审批待办',
    'system:workflow:decide', NULL, NULL, 40, TRUE, NULL, NULL),
  (110020, 110001, 'API', 'T', 'system:workflow:api:list', '流程与本人申请',
    'system:workflow:list', NULL, NULL, 200, TRUE, 'GET', '/system/workflow'),
  (110021, 110001, 'API', 'T', 'system:workflow:api:bpmn', '读取流程图',
    'system:workflow:list', NULL, NULL, 210, TRUE, 'GET', '/system/workflow/{id}/bpmn'),
  (110022, 110001, 'API', 'T', 'system:workflow:api:publish', '发布审批定义',
    'system:workflow:design', NULL, NULL, 220, TRUE, 'POST', '/system/workflow'),
  (110023, 110001, 'API', 'T', 'system:workflow:api:start', '发起流程',
    'system:workflow:start', NULL, NULL, 230, TRUE, 'POST', '/system/workflow/{id}/start'),
  (110024, 110001, 'API', 'T', 'system:workflow:api:tasks', '本人待办',
    'system:workflow:decide', NULL, NULL, 240, TRUE, 'GET', '/system/workflow/tasks'),
  (110025, 110001, 'API', 'T', 'system:workflow:api:decide', '提交审批',
    'system:workflow:decide', NULL, NULL, 250, TRUE, 'POST', '/system/workflow/tasks/{id}')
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
