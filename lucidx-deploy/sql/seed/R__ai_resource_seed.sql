-- AI 云版资源种子。
-- 放在 sql/seed 根目录，确保 lucidx-system 的 Flyway 资源复制规则会加载它。
INSERT INTO lx_sys_resource (
  id, parent_id, resource_type, scope, resource_code, resource_name, perms,
  route_path, component, icon, sort_no, visible, http_method, api_pattern
)
VALUES
  (3700, 1000, 'MENU', 'T', 'ai:supplier:list', 'AI 云平台', 'ai:supplier:list',
    '/ai', 'ai/AiSupplierView', 'sparkles', 10, TRUE, NULL, NULL),
  (3702, 3700, 'BUTTON', 'T', 'ai:supplier:create', '新建供应商', 'ai:supplier:create',
    NULL, NULL, NULL, 10, TRUE, NULL, NULL),
  (3703, 3700, 'BUTTON', 'T', 'ai:supplier:update', '编辑供应商', 'ai:supplier:update',
    NULL, NULL, NULL, 20, TRUE, NULL, NULL),
  (3704, 3700, 'BUTTON', 'T', 'ai:supplier:delete', '删除供应商', 'ai:supplier:delete',
    NULL, NULL, NULL, 30, TRUE, NULL, NULL),
  (3710, 3700, 'API', 'T', 'ai:supplier:api:list', '供应商列表', 'ai:supplier:list',
    NULL, NULL, NULL, 20, TRUE, 'GET', '/ai/supplier'),
  (3711, 3700, 'API', 'T', 'ai:supplier:api:create', '创建供应商', 'ai:supplier:create',
    NULL, NULL, NULL, 30, TRUE, 'POST', '/ai/supplier'),
  (3712, 3700, 'API', 'T', 'ai:supplier:api:update', '编辑供应商', 'ai:supplier:update',
    NULL, NULL, NULL, 40, TRUE, 'PUT', '/ai/supplier/{id}'),
  (3713, 3700, 'API', 'T', 'ai:supplier:api:delete', '删除供应商', 'ai:supplier:delete',
    NULL, NULL, NULL, 50, TRUE, 'DELETE', '/ai/supplier/{id}'),

  (3720, 1000, 'MENU', 'T', 'ai:model:list', '模型管理', 'ai:model:list',
    '/ai/model', 'ai/AiModelView', 'cpu', 20, TRUE, NULL, NULL),
  (3721, 3720, 'BUTTON', 'T', 'ai:model:create', '新建模型', 'ai:model:create',
    NULL, NULL, NULL, 10, TRUE, NULL, NULL),
  (3722, 3720, 'BUTTON', 'T', 'ai:model:update', '编辑模型', 'ai:model:update',
    NULL, NULL, NULL, 20, TRUE, NULL, NULL),
  (3723, 3720, 'BUTTON', 'T', 'ai:model:delete', '删除模型', 'ai:model:delete',
    NULL, NULL, NULL, 30, TRUE, NULL, NULL),
  (3730, 3720, 'API', 'T', 'ai:model:api:list', '模型列表', 'ai:model:list',
    NULL, NULL, NULL, 20, TRUE, 'GET', '/ai/model'),
  (3731, 3720, 'API', 'T', 'ai:model:api:create', '创建模型', 'ai:model:create',
    NULL, NULL, NULL, 30, TRUE, 'POST', '/ai/model'),
  (3732, 3720, 'API', 'T', 'ai:model:api:update', '编辑模型', 'ai:model:update',
    NULL, NULL, NULL, 40, TRUE, 'PUT', '/ai/model/{id}'),
  (3733, 3720, 'API', 'T', 'ai:model:api:delete', '删除模型', 'ai:model:delete',
    NULL, NULL, NULL, 50, TRUE, 'DELETE', '/ai/model/{id}'),

  (3740, 1000, 'MENU', 'T', 'ai:knowledge:list', '知识库', 'ai:knowledge:list',
    '/ai/knowledge', 'ai/AiKnowledgeView', 'book-open', 30, TRUE, NULL, NULL),
  (3741, 3740, 'BUTTON', 'T', 'ai:knowledge:create', '新建知识库', 'ai:knowledge:create',
    NULL, NULL, NULL, 10, TRUE, NULL, NULL),
  (3742, 3740, 'BUTTON', 'T', 'ai:knowledge:upload', '上传文档', 'ai:knowledge:upload',
    NULL, NULL, NULL, 20, TRUE, NULL, NULL),
  (3743, 3740, 'BUTTON', 'T', 'ai:knowledge:update', '编辑知识库', 'ai:knowledge:update',
    NULL, NULL, NULL, 30, TRUE, NULL, NULL),
  (3744, 3740, 'BUTTON', 'T', 'ai:knowledge:delete', '删除知识库', 'ai:knowledge:delete',
    NULL, NULL, NULL, 40, TRUE, NULL, NULL),
  (3750, 3740, 'API', 'T', 'ai:knowledge:api:list', '知识库列表', 'ai:knowledge:list',
    NULL, NULL, NULL, 30, TRUE, 'GET', '/ai/knowledge-base'),
  (3751, 3740, 'API', 'T', 'ai:knowledge:api:create', '创建知识库', 'ai:knowledge:create',
    NULL, NULL, NULL, 40, TRUE, 'POST', '/ai/knowledge-base'),
  (3752, 3740, 'API', 'T', 'ai:knowledge:api:upload', '上传知识文档', 'ai:knowledge:upload',
    NULL, NULL, NULL, 50, TRUE, 'POST', '/ai/knowledge-base/{id}/documents'),
  (3753, 3740, 'API', 'T', 'ai:knowledge:api:search', '检索知识库', 'ai:knowledge:list',
    NULL, NULL, NULL, 60, TRUE, 'GET', '/ai/knowledge-base/{id}/search'),
  (3754, 3740, 'API', 'T', 'ai:knowledge:api:update', '编辑知识库', 'ai:knowledge:update',
    NULL, NULL, NULL, 70, TRUE, 'PUT', '/ai/knowledge-base/{id}'),
  (3755, 3740, 'API', 'T', 'ai:knowledge:api:delete', '删除知识库', 'ai:knowledge:delete',
    NULL, NULL, NULL, 80, TRUE, 'DELETE', '/ai/knowledge-base/{id}'),

  (3760, 1000, 'MENU', 'T', 'ai:agent:list', 'Agent 管理', 'ai:agent:list',
    '/ai/agent', 'ai/AiAgentView', 'bot', 40, TRUE, NULL, NULL),
  (3761, 3760, 'BUTTON', 'T', 'ai:agent:create', '新建 Agent', 'ai:agent:create',
    NULL, NULL, NULL, 10, TRUE, NULL, NULL),
  (3762, 3760, 'BUTTON', 'T', 'ai:agent:publish', '发布 Agent', 'ai:agent:publish',
    NULL, NULL, NULL, 20, TRUE, NULL, NULL),
  (3763, 3760, 'BUTTON', 'T', 'ai:agent:update', '编辑 Agent', 'ai:agent:update',
    NULL, NULL, NULL, 30, TRUE, NULL, NULL),
  (3764, 3760, 'BUTTON', 'T', 'ai:agent:delete', '删除 Agent', 'ai:agent:delete',
    NULL, NULL, NULL, 40, TRUE, NULL, NULL),
  (3770, 3760, 'API', 'T', 'ai:agent:api:list', 'Agent 列表', 'ai:agent:list',
    NULL, NULL, NULL, 30, TRUE, 'GET', '/ai/agent'),
  (3771, 3760, 'API', 'T', 'ai:agent:api:create', '创建 Agent', 'ai:agent:create',
    NULL, NULL, NULL, 40, TRUE, 'POST', '/ai/agent'),
  (3772, 3760, 'API', 'T', 'ai:agent:api:publish', '发布 Agent', 'ai:agent:publish',
    NULL, NULL, NULL, 50, TRUE, 'POST', '/ai/agent/{id}/publish')
  ,(3773, 3760, 'API', 'T', 'ai:agent:api:update', '编辑 Agent', 'ai:agent:update',
    NULL, NULL, NULL, 60, TRUE, 'PUT', '/ai/agent/{id}')
  ,(3774, 3760, 'API', 'T', 'ai:agent:api:delete', '删除 Agent', 'ai:agent:delete',
    NULL, NULL, NULL, 70, TRUE, 'DELETE', '/ai/agent/{id}')
ON CONFLICT (id) DO UPDATE SET
  parent_id = EXCLUDED.parent_id,
  resource_type = EXCLUDED.resource_type,
  scope = EXCLUDED.scope,
  resource_code = EXCLUDED.resource_code,
  resource_name = EXCLUDED.resource_name,
  perms = EXCLUDED.perms,
  route_path = EXCLUDED.route_path,
  component = EXCLUDED.component,
  icon = EXCLUDED.icon,
  sort_no = EXCLUDED.sort_no,
  visible = EXCLUDED.visible,
  http_method = EXCLUDED.http_method,
  api_pattern = EXCLUDED.api_pattern;

-- 平台管理员默认可以看到和管理 AI 云版资源。
INSERT INTO lx_sys_role_resource (role_id, resource_id)
SELECT r.id, res.id
FROM lx_sys_role r
JOIN lx_sys_tenant t ON t.id = r.tenant_id
JOIN lx_sys_resource res ON res.id BETWEEN 3700 AND 3799
WHERE r.role_code = 'ROLE_ADMIN'
  AND t.tenant_type = 'PLATFORM'
ON CONFLICT DO NOTHING;
