-- =============================================================================
-- 平台基础资源树种子（可重复执行）
--
-- 设计要点（2.5）：
--   * DIR / MENU / BUTTON / API 共一棵树：菜单与接口权限同一个来源
--   * BUTTON 与 API 共用同一个 perms 字符串 → 结构上不可能「有按钮无接口权限」
--   * API 行统一挂在所属模块的 DIR/MENU 下，不另建第二棵树
--   * 主键写死，便于幂等与后续引用；ON CONFLICT 不带列目标（环境间主键构成无关）
--   * scope：P=平台专属（租户管理），T=租户可用
-- =============================================================================

INSERT INTO lx_sys_resource
(id, parent_id, resource_type, scope, resource_code, resource_name, perms, route_path, component, icon,
 sort_no, visible, http_method, api_pattern)
VALUES
-- ---------------------------------------------------------------------------
-- 目录：系统管理
-- ---------------------------------------------------------------------------
(1000, 0, 'DIR', 'T', 'system', '系统管理', NULL, '/system', NULL, 'settings', 10, TRUE, NULL, NULL),

-- ---------------------------------------------------------------------------
-- 菜单：租户管理（平台专属，只有平台租户能看到）
-- ---------------------------------------------------------------------------
(1100, 1000, 'MENU', 'P', 'system:tenant:list', '租户管理', 'system:tenant:list', '/system/tenant',
 'system/tenant/index', 'building', 10, TRUE, NULL, NULL),
(1101, 1100, 'BUTTON', 'P', 'system:tenant:create', '新建租户', 'system:tenant:create', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
(1102, 1100, 'BUTTON', 'P', 'system:tenant:update', '编辑租户', 'system:tenant:update', NULL, NULL, NULL, 20, TRUE, NULL, NULL),
(1103, 1100, 'BUTTON', 'P', 'system:tenant:delete', '删除租户', 'system:tenant:delete', NULL, NULL, NULL, 30, TRUE, NULL, NULL),
(1104, 1100, 'BUTTON', 'P', 'system:tenant:assign-package', '配置产品包', 'system:tenant:assign-package', NULL, NULL, NULL, 40, TRUE, NULL,
 NULL),

-- ---------------------------------------------------------------------------
-- 菜单：用户管理
-- ---------------------------------------------------------------------------
(1200, 1000, 'MENU', 'T', 'system:user:list', '用户管理', 'system:user:list', '/system/user',
 'system/user/index', 'users', 20, TRUE, NULL, NULL),
(1201, 1200, 'BUTTON', 'T', 'system:user:create', '新建用户', 'system:user:create', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
(1202, 1200, 'BUTTON', 'T', 'system:user:update', '编辑用户', 'system:user:update', NULL, NULL, NULL, 20, TRUE, NULL, NULL),
(1203, 1200, 'BUTTON', 'T', 'system:user:delete', '删除用户', 'system:user:delete', NULL, NULL, NULL, 30, TRUE, NULL, NULL),
(1204, 1200, 'BUTTON', 'T', 'system:user:reset-password', '重置密码', 'system:user:reset-password', NULL, NULL, NULL, 40, TRUE, NULL, NULL),

-- ---------------------------------------------------------------------------
-- 菜单：角色管理
-- ---------------------------------------------------------------------------
(1300, 1000, 'MENU', 'T', 'system:role:list', '角色管理', 'system:role:list', '/system/role',
 'system/role/index', 'shield', 30, TRUE, NULL, NULL),
(1301, 1300, 'BUTTON', 'T', 'system:role:create', '新建角色', 'system:role:create', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
(1302, 1300, 'BUTTON', 'T', 'system:role:update', '编辑角色', 'system:role:update', NULL, NULL, NULL, 20, TRUE, NULL, NULL),
(1303, 1300, 'BUTTON', 'T', 'system:role:delete', '删除角色', 'system:role:delete', NULL, NULL, NULL, 30, TRUE, NULL, NULL),
(1304, 1300, 'BUTTON', 'T', 'system:role:assign', '分配资源', 'system:role:assign', NULL, NULL, NULL, 40, TRUE, NULL, NULL),

-- ---------------------------------------------------------------------------
-- 菜单：菜单管理
-- ---------------------------------------------------------------------------
(1400, 1000, 'MENU', 'T', 'system:menu:list', '菜单管理', 'system:menu:list', '/system/menu',
 'system/menu/index', 'tree', 40, TRUE, NULL, NULL),
(1401, 1400, 'BUTTON', 'T', 'system:menu:create', '新建资源', 'system:menu:create', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
(1402, 1400, 'BUTTON', 'T', 'system:menu:update', '编辑资源', 'system:menu:update', NULL, NULL, NULL, 20, TRUE, NULL, NULL),
(1403, 1400, 'BUTTON', 'T', 'system:menu:delete', '删除资源', 'system:menu:delete', NULL, NULL, NULL, 30, TRUE, NULL, NULL),

-- ---------------------------------------------------------------------------
-- 菜单：字典管理
-- ---------------------------------------------------------------------------
(1500, 1000, 'MENU', 'T', 'system:dict:list', '字典管理', 'system:dict:list', '/system/dict',
 'system/dict/index', 'book', 50, TRUE, NULL, NULL),
(1501, 1500, 'BUTTON', 'T', 'system:dict:create', '新建字典', 'system:dict:create', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
(1502, 1500, 'BUTTON', 'T', 'system:dict:update', '编辑字典', 'system:dict:update', NULL, NULL, NULL, 20, TRUE, NULL, NULL),
(1503, 1500, 'BUTTON', 'T', 'system:dict:delete', '删除字典', 'system:dict:delete', NULL, NULL, NULL, 30, TRUE, NULL, NULL),

-- ---------------------------------------------------------------------------
-- API：租户（perms 与同名 BUTTON 完全一致）
-- ---------------------------------------------------------------------------
(1800, 1100, 'API', 'P', 'system:tenant:api:page', '租户分页', 'system:tenant:list', NULL, NULL, NULL, 10, TRUE, 'GET',
 '/system/tenant/page'),
(1801, 1100, 'API', 'P', 'system:tenant:api:get', '租户详情', 'system:tenant:list', NULL, NULL, NULL, 20, TRUE, 'GET',
 '/system/tenant/{id}'),
(1802, 1100, 'API', 'P', 'system:tenant:api:create', '新建租户接口', 'system:tenant:create', NULL, NULL, NULL, 30, TRUE, 'POST',
 '/system/tenant'),
(1803, 1100, 'API', 'P', 'system:tenant:api:update', '编辑租户接口', 'system:tenant:update', NULL, NULL, NULL, 40, TRUE, 'PUT',
 '/system/tenant'),
(1804, 1100, 'API', 'P', 'system:tenant:api:delete', '删除租户接口', 'system:tenant:delete', NULL, NULL, NULL, 50, TRUE, 'DELETE',
 '/system/tenant/{id}'),
(1805, 1100, 'API', 'P', 'system:tenant:api:status', '启停租户接口', 'system:tenant:update', NULL, NULL, NULL, 60, TRUE, 'PUT',
 '/system/tenant/{id}/status'),
(1806, 1100, 'API', 'P', 'system:tenant:api:pool-get', '查询权限池接口', 'system:tenant:list', NULL, NULL, NULL, 70, TRUE, 'GET',
 '/system/tenant/{id}/resources'),
(1807, 1100, 'API', 'P', 'system:tenant:api:pool-put', '授权权限池接口', 'system:tenant:update', NULL, NULL, NULL, 80, TRUE, 'PUT',
 '/system/tenant/{id}/resources'),
(1808, 1100, 'API', 'P', 'system:tenant:api:package-get', '租户产品包配置', 'system:tenant:list', NULL, NULL, NULL, 90, TRUE, 'GET',
 '/system/tenant/{id}/package'),
(1809, 1100, 'API', 'P', 'system:tenant:api:package-preview', '租户产品包变更预览', 'system:tenant:assign-package', NULL, NULL, NULL, 100,
 TRUE, 'POST', '/system/tenant/{id}/package/preview'),
(1817, 1100, 'API', 'P', 'system:tenant:api:package-bind', '绑定租户产品包', 'system:tenant:assign-package', NULL, NULL, NULL, 110, TRUE,
 'PUT', '/system/tenant/{id}/package'),

-- ---------------------------------------------------------------------------
-- API：用户
-- ---------------------------------------------------------------------------
(1810, 1200, 'API', 'T', 'system:user:api:page', '用户分页', 'system:user:list', NULL, NULL, NULL, 10, TRUE, 'GET', '/system/user/page'),
(1811, 1200, 'API', 'T', 'system:user:api:get', '用户详情', 'system:user:list', NULL, NULL, NULL, 20, TRUE, 'GET', '/system/user/{id}'),
(1812, 1200, 'API', 'T', 'system:user:api:create', '新建用户接口', 'system:user:create', NULL, NULL, NULL, 30, TRUE, 'POST',
 '/system/user'),
(1813, 1200, 'API', 'T', 'system:user:api:update', '编辑用户接口', 'system:user:update', NULL, NULL, NULL, 40, TRUE, 'PUT', '/system/user'),
(1814, 1200, 'API', 'T', 'system:user:api:delete', '删除用户接口', 'system:user:delete', NULL, NULL, NULL, 50, TRUE, 'DELETE',
 '/system/user/{id}'),
(1815, 1200, 'API', 'T', 'system:user:api:reset-password', '重置密码接口', 'system:user:reset-password', NULL, NULL, NULL, 60, TRUE, 'PUT',
 '/system/user/{id}/password'),
(1816, 1200, 'API', 'T', 'system:user:api:roles', '绑定角色接口', 'system:user:update', NULL, NULL, NULL, 70, TRUE, 'PUT',
 '/system/user/{id}/roles'),

-- ---------------------------------------------------------------------------
-- API：角色
-- ---------------------------------------------------------------------------
(1820, 1300, 'API', 'T', 'system:role:api:page', '角色分页', 'system:role:list', NULL, NULL, NULL, 10, TRUE, 'GET', '/system/role/page'),
(1821, 1300, 'API', 'T', 'system:role:api:get', '角色详情', 'system:role:list', NULL, NULL, NULL, 20, TRUE, 'GET', '/system/role/{id}'),
(1822, 1300, 'API', 'T', 'system:role:api:create', '新建角色接口', 'system:role:create', NULL, NULL, NULL, 30, TRUE, 'POST',
 '/system/role'),
(1823, 1300, 'API', 'T', 'system:role:api:update', '编辑角色接口', 'system:role:update', NULL, NULL, NULL, 40, TRUE, 'PUT', '/system/role'),
(1824, 1300, 'API', 'T', 'system:role:api:delete', '删除角色接口', 'system:role:delete', NULL, NULL, NULL, 50, TRUE, 'DELETE',
 '/system/role/{id}'),
(1825, 1300, 'API', 'T', 'system:role:api:assign', '分配资源接口', 'system:role:assign', NULL, NULL, NULL, 60, TRUE, 'PUT',
 '/system/role/{id}/resources'),
(1826, 1300, 'API', 'T', 'system:role:api:preview', '授权差集预览接口', 'system:role:assign', NULL, NULL, NULL, 70, TRUE, 'POST',
 '/system/role/{id}/resources/preview'),

-- ---------------------------------------------------------------------------
-- API：菜单管理（资源树）
-- ---------------------------------------------------------------------------
(1830, 1400, 'API', 'T', 'system:menu:api:tree', '资源树', 'system:menu:list', NULL, NULL, NULL, 10, TRUE, 'GET', '/system/menu/tree'),
(1831, 1400, 'API', 'T', 'system:menu:api:nav', '导航树', 'system:menu:list', NULL, NULL, NULL, 20, TRUE, 'GET', '/system/menu/nav'),
(1832, 1400, 'API', 'T', 'system:menu:api:create', '新建资源接口', 'system:menu:create', NULL, NULL, NULL, 30, TRUE, 'POST',
 '/system/menu'),
(1833, 1400, 'API', 'T', 'system:menu:api:update', '编辑资源接口', 'system:menu:update', NULL, NULL, NULL, 40, TRUE, 'PUT', '/system/menu'),
(1834, 1400, 'API', 'T', 'system:menu:api:delete', '删除资源接口', 'system:menu:delete', NULL, NULL, NULL, 50, TRUE, 'DELETE',
 '/system/menu/{id}'),

-- ---------------------------------------------------------------------------
-- API：字典
-- ---------------------------------------------------------------------------
(1840, 1500, 'API', 'T', 'system:dict:api:page', '字典分页', 'system:dict:list', NULL, NULL, NULL, 10, TRUE, 'GET', '/system/dict/page'),
(1841, 1500, 'API', 'T', 'system:dict:api:items', '字典项列表', 'system:dict:list', NULL, NULL, NULL, 20, TRUE, 'GET',
 '/system/dict/{typeCode}/items'),
(1842, 1500, 'API', 'T', 'system:dict:api:create', '新建字典接口', 'system:dict:create', NULL, NULL, NULL, 30, TRUE, 'POST',
 '/system/dict'),
(1843, 1500, 'API', 'T', 'system:dict:api:update', '编辑字典接口', 'system:dict:update', NULL, NULL, NULL, 40, TRUE, 'PUT', '/system/dict'),
(1844, 1500, 'API', 'T', 'system:dict:api:delete', '删除字典接口', 'system:dict:delete', NULL, NULL, NULL, 50, TRUE, 'DELETE',
 '/system/dict/{id}'),
(1845, 1500, 'API', 'T', 'system:dict:api:type-tree', '字典类型树', 'system:dict:list', NULL, NULL, NULL, 60, TRUE, 'GET',
 '/system/dict/type/tree'),
(1846, 1500, 'API', 'T', 'system:dict:api:type-create', '新建字典类型接口', 'system:dict:create', NULL, NULL, NULL, 70, TRUE, 'POST',
 '/system/dict/type'),
(1847, 1500, 'API', 'T', 'system:dict:api:type-update', '编辑字典类型接口', 'system:dict:update', NULL, NULL, NULL, 80, TRUE, 'PUT',
 '/system/dict/type'),
(1848, 1500, 'API', 'T', 'system:dict:api:type-delete', '删除字典类型接口', 'system:dict:delete', NULL, NULL, NULL, 90, TRUE, 'DELETE',
 '/system/dict/type/{id}'),
(1849, 1500, 'API', 'T', 'system:dict:api:batch-status', '批量启停字典接口', 'system:dict:update', NULL, NULL, NULL, 100, TRUE, 'PUT',
 '/system/dict/batch/status'),
(1850, 1500, 'API', 'T', 'system:dict:api:batch-delete', '批量删除字典接口', 'system:dict:delete', NULL, NULL, NULL, 110, TRUE, 'POST',
 '/system/dict/batch/delete'),
(1851, 1500, 'API', 'T', 'system:dict:api:import', '导入字典接口', 'system:dict:create', NULL, NULL, NULL, 120, TRUE, 'POST',
 '/system/dict/import'),
(1852, 1500, 'API', 'T', 'system:dict:api:export', '导出字典接口', 'system:dict:list', NULL, NULL, NULL, 130, TRUE, 'GET',
 '/system/dict/export'),

-- ---------------------------------------------------------------------------
-- 菜单：产品包管理（平台专属）
-- ---------------------------------------------------------------------------
(1700, 1000, 'MENU', 'P', 'system:package:list', '产品包管理', 'system:package:list', '/system/package',
 'system/package/index', 'package', 70, TRUE, NULL, NULL),
(1701, 1700, 'BUTTON', 'P', 'system:package:create', '新建产品包', 'system:package:create', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
(1702, 1700, 'BUTTON', 'P', 'system:package:update', '编辑产品包', 'system:package:update', NULL, NULL, NULL, 20, TRUE, NULL, NULL),
(1703, 1700, 'BUTTON', 'P', 'system:package:delete', '删除产品包', 'system:package:delete', NULL, NULL, NULL, 30, TRUE, NULL, NULL),

-- ---------------------------------------------------------------------------
-- 菜单：API Key（独立菜单）
-- ---------------------------------------------------------------------------
(1600, 1000, 'MENU', 'T', 'system:apikey:list', 'API Key', 'system:apikey:list', '/system/apikey',
 'system/apikey/index', 'key', 60, TRUE, NULL, NULL),
(1601, 1600, 'BUTTON', 'T', 'system:apikey:create', '新建 API Key', 'system:apikey:create', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
(1602, 1600, 'BUTTON', 'T', 'system:apikey:update', '编辑 API Key', 'system:apikey:update', NULL, NULL, NULL, 20, TRUE, NULL, NULL),
(1603, 1600, 'BUTTON', 'T', 'system:apikey:delete', '删除 API Key', 'system:apikey:delete', NULL, NULL, NULL, 30, TRUE, NULL, NULL),
(1604, 1600, 'BUTTON', 'T', 'system:apikey:authorize', 'API 授权', 'system:apikey:authorize', NULL, NULL, NULL, 40, TRUE, NULL, NULL),
(1605, 1600, 'BUTTON', 'T', 'system:apikey:sync', '同步 API 路由', 'system:apikey:sync', NULL, NULL, NULL, 50, TRUE, NULL, NULL),
(1606, 1600, 'BUTTON', 'T', 'system:apikey:debug', 'API 调试', 'system:apikey:debug', NULL, NULL, NULL, 60, TRUE, NULL, NULL),

-- ---------------------------------------------------------------------------
-- API：API Key 与 OpenAPI 路由
-- ---------------------------------------------------------------------------
(1860, 1600, 'API', 'T', 'system:apikey:api:page', 'API Key 分页', 'system:apikey:list', NULL, NULL, NULL, 10, TRUE, 'GET',
 '/system/apikey/page'),
(1861, 1600, 'API', 'T', 'system:apikey:api:get', 'API Key 详情', 'system:apikey:list', NULL, NULL, NULL, 20, TRUE, 'GET',
 '/system/apikey/{id}'),
(1862, 1600, 'API', 'T', 'system:apikey:api:create', '新建 API Key 接口', 'system:apikey:create', NULL, NULL, NULL, 30, TRUE, 'POST',
 '/system/apikey'),
(1863, 1600, 'API', 'T', 'system:apikey:api:update', '编辑 API Key 接口', 'system:apikey:update', NULL, NULL, NULL, 40, TRUE, 'PUT',
 '/system/apikey'),
(1864, 1600, 'API', 'T', 'system:apikey:api:delete', '删除 API Key 接口', 'system:apikey:delete', NULL, NULL, NULL, 50, TRUE, 'DELETE',
 '/system/apikey/{id}'),
(1865, 1600, 'API', 'T', 'system:apikey:api:rotate', '更新副本接口', 'system:apikey:update', NULL, NULL, NULL, 60, TRUE, 'POST',
 '/system/apikey/{id}/rotate-secret'),
(1866, 1600, 'API', 'T', 'system:apikey:api:credential', '凭证查询接口', 'system:apikey:list', NULL, NULL, NULL, 70, TRUE, 'GET',
 '/system/apikey/{id}/credential'),
(1867, 1600, 'API', 'T', 'system:apikey:api:bind', '绑定用户接口', 'system:apikey:update', NULL, NULL, NULL, 80, TRUE, 'PUT',
 '/system/apikey/{id}/bind'),
(1868, 1600, 'API', 'T', 'system:apikey:api:unbind', '解绑用户接口', 'system:apikey:update', NULL, NULL, NULL, 90, TRUE, 'PUT',
 '/system/apikey/{id}/unbind'),
(1869, 1600, 'API', 'T', 'system:apikey:api:status', '启停 API Key 接口', 'system:apikey:update', NULL, NULL, NULL, 100, TRUE, 'PUT',
 '/system/apikey/{id}/status'),
(1870, 1600, 'API', 'T', 'system:apikey:api:routes-get', '查询 API 授权接口', 'system:apikey:list', NULL, NULL, NULL, 110, TRUE, 'GET',
 '/system/apikey/{id}/routes'),
(1871, 1600, 'API', 'T', 'system:apikey:api:routes-put', '保存 API 授权接口', 'system:apikey:authorize', NULL, NULL, NULL, 120, TRUE, 'PUT',
 '/system/apikey/{id}/routes'),
(1872, 1600, 'API', 'T', 'system:apikey:api:sync', '重新同步 API Key 接口', 'system:apikey:sync', NULL, NULL, NULL, 130, TRUE, 'POST',
 '/system/apikey/{id}/sync'),
(1873, 1600, 'API', 'T', 'system:apikey:api:users', '绑定候选用户接口', 'system:apikey:list', NULL, NULL, NULL, 140, TRUE, 'GET',
 '/system/apikey/users'),
(1874, 1600, 'API', 'T', 'system:apikey:api:route-page', 'OpenAPI 路由分页', 'system:apikey:list', NULL, NULL, NULL, 150, TRUE, 'GET',
 '/system/apikey/routes/page'),
(1875, 1600, 'API', 'T', 'system:apikey:api:route-create', '新建 OpenAPI 路由接口', 'system:apikey:create', NULL, NULL, NULL, 160, TRUE,
 'POST', '/system/apikey/routes'),
(1876, 1600, 'API', 'T', 'system:apikey:api:route-update', '编辑 OpenAPI 路由接口', 'system:apikey:update', NULL, NULL, NULL, 170, TRUE,
 'PUT', '/system/apikey/routes'),
(1877, 1600, 'API', 'T', 'system:apikey:api:route-delete', '删除 OpenAPI 路由接口', 'system:apikey:delete', NULL, NULL, NULL, 180, TRUE,
 'DELETE', '/system/apikey/routes/{id}'),
(1878, 1600, 'API', 'T', 'system:apikey:api:route-sync', '同步 API 路由接口', 'system:apikey:sync', NULL, NULL, NULL, 190, TRUE, 'POST',
 '/system/apikey/routes/sync'),
(1879, 1600, 'API', 'T', 'system:apikey:api:debug', '请求调试接口', 'system:apikey:debug', NULL, NULL, NULL, 200, TRUE, 'POST',
 '/system/apikey/debug/request'),

-- ---------------------------------------------------------------------------
-- API：产品包管理（平台专属资源，不进入企业套餐）
-- ---------------------------------------------------------------------------
(1880, 1700, 'API', 'P', 'system:package:api:page', '产品包分页', 'system:package:list', NULL, NULL, NULL, 10, TRUE, 'GET',
 '/system/package/page'),
(1881, 1700, 'API', 'P', 'system:package:api:options', '产品包下拉选项', 'system:tenant:assign-package', NULL, NULL, NULL, 20, TRUE, 'GET',
 '/system/package/options'),
(1882, 1700, 'API', 'P', 'system:package:api:get', '产品包详情', 'system:package:list', NULL, NULL, NULL, 30, TRUE, 'GET',
 '/system/package/{id}'),
(1883, 1700, 'API', 'P', 'system:package:api:create', '新建产品包接口', 'system:package:create', NULL, NULL, NULL, 40, TRUE, 'POST',
 '/system/package'),
(1884, 1700, 'API', 'P', 'system:package:api:update', '编辑产品包接口', 'system:package:update', NULL, NULL, NULL, 50, TRUE, 'PUT',
 '/system/package'),
(1885, 1700, 'API', 'P', 'system:package:api:impact-preview', '产品包影响预览接口', 'system:package:update', NULL, NULL, NULL, 60, TRUE,
 'POST', '/system/package/impact-preview'),
(1886, 1700, 'API', 'P', 'system:package:api:delete', '删除产品包接口', 'system:package:delete', NULL, NULL, NULL, 70, TRUE, 'DELETE',
 '/system/package/{id}')
ON CONFLICT DO NOTHING;

-- ---------------------------------------------------------------------------
-- 平台管理员仅补齐基础版本的明确资源。新增扩展域必须由管理员授权。
-- 企业侧菜单由平台/租户管理员在角色管理中按需授权。
-- ---------------------------------------------------------------------------
INSERT INTO lx_sys_role_resource (role_id, resource_id)
SELECT r.id, res.id
FROM lx_sys_role r
       JOIN lx_sys_tenant t ON t.id = r.tenant_id
       CROSS JOIN lx_sys_resource res
WHERE r.role_code = 'ROLE_ADMIN'
  AND t.tenant_type = 'PLATFORM'
  AND (
    res.id = 1000
    OR res.id BETWEEN 1100 AND 1104
    OR res.id BETWEEN 1200 AND 1212
    OR res.id BETWEEN 1300 AND 1304
    OR res.id BETWEEN 1400 AND 1403
    OR res.id BETWEEN 1500 AND 1503
    OR res.id BETWEEN 1600 AND 1606
    OR res.id BETWEEN 1700 AND 1703
    OR res.id BETWEEN 1800 AND 1817
    OR res.id BETWEEN 1820 AND 1827
    OR res.id BETWEEN 1830 AND 1834
    OR res.id BETWEEN 1840 AND 1852
    OR res.id BETWEEN 1860 AND 1886
    OR res.id BETWEEN 1900 AND 1921
    OR res.id BETWEEN 1930 AND 1932
    OR res.id BETWEEN 3000 AND 3003
    OR res.id BETWEEN 3100 AND 3103
    OR res.id BETWEEN 3200 AND 3203
    OR res.id BETWEEN 3300 AND 3301
  )
ON CONFLICT DO NOTHING;
