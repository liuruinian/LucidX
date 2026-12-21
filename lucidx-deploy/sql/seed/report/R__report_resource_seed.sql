-- lucidx-resources 120000 120099
-- 仅注册资源，授权由管理员审核后单独执行。
INSERT INTO lx_sys_resource (
  id, parent_id, resource_type, scope, resource_code, resource_name, perms,
  route_path, component, sort_no, visible, http_method, api_pattern
)
SELECT incoming.*
FROM (VALUES
  (120000, 0, 'DIR', 'T', 'extension:report', '经营报表', NULL,
    NULL, NULL, 120, TRUE, NULL, NULL),
  (120001, 120000, 'MENU', 'T', 'system:report:list', '经营报表', 'system:report:list',
    '/system/report', 'system/report/index', 10, TRUE, NULL, NULL),
  (120002, 120001, 'BUTTON', 'T', 'system:report:design', '保存报表',
    'system:report:design', NULL, NULL, 20, TRUE, NULL, NULL),
  (120003, 120001, 'BUTTON', 'T', 'system:report:record', '登记明细',
    'system:report:record', NULL, NULL, 30, TRUE, NULL, NULL),
  (120004, 120001, 'BUTTON', 'T', 'system:report:export', '导出报表',
    'system:report:export', NULL, NULL, 40, TRUE, NULL, NULL),
  (120005, 120001, 'BUTTON', 'T', 'system:report:field:email:write', '登记邮箱',
    'system:report:field:email:write', NULL, NULL, 50, TRUE, NULL, NULL),
  (120006, 120001, 'BUTTON', 'T', 'system:report:field:email:masked', '脱敏邮箱',
    'system:report:field:email:masked', NULL, NULL, 60, TRUE, NULL, NULL),
  (120007, 120001, 'BUTTON', 'T', 'system:report:field:email:raw', '查看邮箱原文',
    'system:report:field:email:raw', NULL, NULL, 70, TRUE, NULL, NULL),
  (120020, 120001, 'API', 'T', 'system:report:api:list', '报表清单',
    'system:report:list', NULL, NULL, 200, TRUE, 'GET', '/system/report'),
  (120021, 120001, 'API', 'T', 'system:report:api:preview', '预览报表',
    'system:report:list', NULL, NULL, 210, TRUE, 'GET', '/system/report/{id}/preview'),
  (120022, 120001, 'API', 'T', 'system:report:api:publish', '发布报表',
    'system:report:design', NULL, NULL, 220, TRUE, 'POST', '/system/report'),
  (120023, 120001, 'API', 'T', 'system:report:api:record', '新增台账',
    'system:report:record', NULL, NULL, 230, TRUE, 'POST', '/system/report/entries'),
  (120024, 120001, 'API', 'T', 'system:report:api:export', '文件导出',
    'system:report:export', NULL, NULL, 240, TRUE, 'GET', '/system/report/{id}/export')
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
