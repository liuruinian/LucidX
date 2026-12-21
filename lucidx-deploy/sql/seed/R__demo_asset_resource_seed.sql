-- lucidx-codegen:v1 system:asset
-- lucidx-resources 100000 100099
-- 仅注册资源，授权由管理员审核后单独执行。
INSERT INTO lx_sys_resource (
  id, parent_id, resource_type, scope, resource_code, resource_name, perms,
  route_path, component, sort_no, visible, http_method, api_pattern
)
SELECT incoming.*
FROM (VALUES
  (100000, 1000, 'MENU', 'T', 'system:asset:list', '资产管理', 'system:asset:list',
    '/system/asset', 'system/asset/index', 100, TRUE, NULL, NULL),
  (100001, 100000, 'BUTTON', 'T', 'system:asset:create', '新增资产',
    'system:asset:create', NULL, NULL, 10, TRUE, NULL, NULL),
  (100002, 100000, 'BUTTON', 'T', 'system:asset:update', '编辑资产',
    'system:asset:update', NULL, NULL, 11, TRUE, NULL, NULL),
  (100003, 100000, 'BUTTON', 'T', 'system:asset:delete', '删除资产',
    'system:asset:delete', NULL, NULL, 12, TRUE, NULL, NULL),
  (100004, 100000, 'API', 'T', 'system:asset:api:page', '资产分页接口',
    'system:asset:list', NULL, NULL, 20, TRUE, 'GET', '/system/asset/page'),
  (100005, 100000, 'API', 'T', 'system:asset:api:detail', '资产详情接口',
    'system:asset:list', NULL, NULL, 21, TRUE, 'GET', '/system/asset/{id}'),
  (100006, 100000, 'API', 'T', 'system:asset:api:create', '资产新增接口',
    'system:asset:create', NULL, NULL, 22, TRUE, 'POST', '/system/asset'),
  (100007, 100000, 'API', 'T', 'system:asset:api:update', '资产编辑接口',
    'system:asset:update', NULL, NULL, 23, TRUE, 'PUT', '/system/asset/{id}'),
  (100008, 100000, 'API', 'T', 'system:asset:api:delete', '资产删除接口',
    'system:asset:delete', NULL, NULL, 24, TRUE, 'DELETE', '/system/asset/{id}'),
  (100009, 100000, 'BUTTON', 'T', 'system:asset:field:email:raw',
    '联系邮箱查看原文', 'system:asset:field:email:raw', NULL, NULL, 30, TRUE, NULL, NULL),
  (100010, 100000, 'BUTTON', 'T', 'system:asset:field:email:masked',
    '联系邮箱脱敏查看', 'system:asset:field:email:masked', NULL, NULL, 31, TRUE, NULL, NULL),
  (100011, 100000, 'BUTTON', 'T', 'system:asset:field:email:write',
    '联系邮箱修改', 'system:asset:field:email:write', NULL, NULL, 32, TRUE, NULL, NULL),
  (100012, 100000, 'BUTTON', 'T', 'system:asset:import', '导入资产',
    'system:asset:import', NULL, NULL, 40, TRUE, NULL, NULL),
  (100013, 100000, 'BUTTON', 'T', 'system:asset:export', '导出资产',
    'system:asset:export', NULL, NULL, 41, TRUE, NULL, NULL),
  (100014, 100000, 'API', 'T', 'system:asset:api:import', '资产导入接口',
    'system:asset:import', NULL, NULL, 42, TRUE, 'POST', '/system/asset/import'),
  (100015, 100000, 'API', 'T', 'system:asset:api:export', '资产导出接口',
    'system:asset:export', NULL, NULL, 43, TRUE, 'GET', '/system/asset/export')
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
