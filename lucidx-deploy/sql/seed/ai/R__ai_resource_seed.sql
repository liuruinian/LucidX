-- AI resources are registered separately from the optional AI service migration.
-- This seed is consumed when the AI product package is installed into System.
INSERT INTO lx_sys_resource
(id, parent_id, resource_type, scope, resource_code, resource_name, perms,
 route_path, component, icon, sort_no, visible, http_method, api_pattern)
VALUES
(3700, 0, 'DIR', 'T', 'ai', 'AI 平台', NULL, NULL, NULL, 'sparkles', 370, TRUE, NULL, NULL),
(3701, 3700, 'MENU', 'T', 'ai:supplier:list', '模型供应商', 'ai:supplier:list', '/ai', 'ai/index', 'sparkles', 10, TRUE, NULL, NULL),
(3702, 3701, 'BUTTON', 'T', 'ai:supplier:create', '新建供应商', 'ai:supplier:create', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
(3710, 3701, 'API', 'T', 'ai:supplier:api:list', '供应商列表', 'ai:supplier:list', NULL, NULL, NULL, 20, TRUE, 'GET', '/ai/supplier'),
(3711, 3701, 'API', 'T', 'ai:supplier:api:create', '创建供应商', 'ai:supplier:create', NULL, NULL, NULL, 30, TRUE, 'POST', '/ai/supplier')
ON CONFLICT DO NOTHING;
