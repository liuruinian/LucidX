-- A1 组织目录资源；菜单、按钮和接口使用同一权限口径。
INSERT INTO lx_sys_resource
(id, parent_id, resource_type, scope, resource_code, resource_name, perms, route_path, component, icon,
 sort_no, visible, http_method, api_pattern)
VALUES (3000, 1000, 'MENU', 'T', 'system:organization:list', '组织管理', 'system:organization:list', '/system/organization',
        'system/organization/index', 'building', 80, TRUE, NULL, NULL),
       (3001, 3000, 'BUTTON', 'T', 'system:organization:create', '新建组织', 'system:organization:create', NULL, NULL, NULL, 10, TRUE, NULL,
        NULL),
       (3002, 3000, 'BUTTON', 'T', 'system:organization:update', '编辑组织', 'system:organization:update', NULL, NULL, NULL, 20, TRUE, NULL,
        NULL),
       (3003, 3000, 'BUTTON', 'T', 'system:organization:delete', '删除组织', 'system:organization:delete', NULL, NULL, NULL, 30, TRUE, NULL,
        NULL),
       (3100, 1000, 'MENU', 'T', 'system:department:list', '部门管理', 'system:department:list', '/system/department',
        'system/department/index', 'tree', 90, TRUE, NULL, NULL),
       (3101, 3100, 'BUTTON', 'T', 'system:department:create', '新建部门', 'system:department:create', NULL, NULL, NULL, 10, TRUE, NULL,
        NULL),
       (3102, 3100, 'BUTTON', 'T', 'system:department:update', '编辑部门', 'system:department:update', NULL, NULL, NULL, 20, TRUE, NULL,
        NULL),
       (3103, 3100, 'BUTTON', 'T', 'system:department:delete', '删除部门', 'system:department:delete', NULL, NULL, NULL, 30, TRUE, NULL,
        NULL),
       (3200, 1000, 'MENU', 'T', 'system:post:list', '岗位管理', 'system:post:list', '/system/post', 'system/post/index', 'users', 100,
        TRUE, NULL, NULL),
       (3201, 3200, 'BUTTON', 'T', 'system:post:create', '新建岗位', 'system:post:create', NULL, NULL, NULL, 10, TRUE, NULL, NULL),
       (3202, 3200, 'BUTTON', 'T', 'system:post:update', '编辑岗位', 'system:post:update', NULL, NULL, NULL, 20, TRUE, NULL, NULL),
       (3203, 3200, 'BUTTON', 'T', 'system:post:delete', '删除岗位', 'system:post:delete', NULL, NULL, NULL, 30, TRUE, NULL, NULL),
       (1205, 1200, 'BUTTON', 'T', 'system:user:assign-membership', '组织归属', 'system:user:assign-membership', NULL, NULL, NULL, 50, TRUE,
        NULL, NULL),
       (1900, 3000, 'API', 'T', 'system:organization:api:page', '组织分页', 'system:organization:list', NULL, NULL, NULL, 10, TRUE, 'GET',
        '/system/organization/page'),
       (1901, 3000, 'API', 'T', 'system:organization:api:get', '组织详情', 'system:organization:list', NULL, NULL, NULL, 20, TRUE, 'GET',
        '/system/organization/{id}'),
       (1902, 3000, 'API', 'T', 'system:organization:api:create', '新建组织接口', 'system:organization:create', NULL, NULL, NULL, 30, TRUE,
        'POST', '/system/organization'),
       (1903, 3000, 'API', 'T', 'system:organization:api:update', '编辑组织接口', 'system:organization:update', NULL, NULL, NULL, 40, TRUE,
        'PUT', '/system/organization'),
       (1904, 3000, 'API', 'T', 'system:organization:api:delete', '删除组织接口', 'system:organization:delete', NULL, NULL, NULL, 50, TRUE,
        'DELETE', '/system/organization/{id}'),
       (1905, 3100, 'API', 'T', 'system:department:api:tree', '部门树', 'system:department:list', NULL, NULL, NULL, 10, TRUE, 'GET',
        '/system/department/tree'),
       (1906, 3100, 'API', 'T', 'system:department:api:organizations', '部门所属组织选项', 'system:department:list', NULL, NULL, NULL, 20,
        TRUE, 'GET', '/system/department/organizations'),
       (1907, 3100, 'API', 'T', 'system:department:api:get', '部门详情', 'system:department:list', NULL, NULL, NULL, 30, TRUE, 'GET',
        '/system/department/{id}'),
       (1908, 3100, 'API', 'T', 'system:department:api:create', '新建部门接口', 'system:department:create', NULL, NULL, NULL, 40, TRUE,
        'POST', '/system/department'),
       (1909, 3100, 'API', 'T', 'system:department:api:update', '编辑部门接口', 'system:department:update', NULL, NULL, NULL, 50, TRUE,
        'PUT', '/system/department'),
       (1910, 3100, 'API', 'T', 'system:department:api:delete', '删除部门接口', 'system:department:delete', NULL, NULL, NULL, 60, TRUE,
        'DELETE', '/system/department/{id}'),
       (1911, 3200, 'API', 'T', 'system:post:api:page', '岗位分页', 'system:post:list', NULL, NULL, NULL, 10, TRUE, 'GET',
        '/system/post/page'),
       (1912, 3200, 'API', 'T', 'system:post:api:organizations', '岗位所属组织选项', 'system:post:list', NULL, NULL, NULL, 20, TRUE, 'GET',
        '/system/post/organizations'),
       (1913, 3200, 'API', 'T', 'system:post:api:get', '岗位详情', 'system:post:list', NULL, NULL, NULL, 30, TRUE, 'GET',
        '/system/post/{id}'),
       (1914, 3200, 'API', 'T', 'system:post:api:create', '新建岗位接口', 'system:post:create', NULL, NULL, NULL, 40, TRUE, 'POST',
        '/system/post'),
       (1915, 3200, 'API', 'T', 'system:post:api:update', '编辑岗位接口', 'system:post:update', NULL, NULL, NULL, 50, TRUE, 'PUT',
        '/system/post'),
       (1916, 3200, 'API', 'T', 'system:post:api:delete', '删除岗位接口', 'system:post:delete', NULL, NULL, NULL, 60, TRUE, 'DELETE',
        '/system/post/{id}'),
       (1917, 1200, 'API', 'T', 'system:user:api:membership-get', '用户组织归属', 'system:user:assign-membership', NULL, NULL, NULL, 80,
        TRUE, 'GET', '/system/user/{id}/membership'),
       (1918, 1200, 'API', 'T', 'system:user:api:membership-put', '保存用户组织归属', 'system:user:assign-membership', NULL, NULL, NULL, 90,
        TRUE, 'PUT', '/system/user/{id}/membership'),
       (1919, 1200, 'API', 'T', 'system:user:api:membership-options', '用户归属目录选项', 'system:user:assign-membership', NULL, NULL, NULL,
        100, TRUE, 'GET', '/system/user/membership-options')
ON CONFLICT DO NOTHING;

-- 只为既有平台管理员补齐新增资源，不静默扩展企业套餐或企业角色。
WITH changed_roles AS (
  INSERT INTO lx_sys_role_resource (role_id, resource_id)
    SELECT r.id, res.id
    FROM lx_sys_role r
           JOIN lx_sys_tenant t ON t.id = r.tenant_id
           CROSS JOIN lx_sys_resource res
    WHERE r.role_code = 'ROLE_ADMIN'
      AND t.tenant_type = 'PLATFORM'
      AND (res.id BETWEEN 1900 AND 1919 OR res.id IN (1205, 3000, 3001, 3002, 3003, 3100, 3101, 3102, 3103, 3200, 3201, 3202, 3203))
    ON CONFLICT DO NOTHING
    RETURNING role_id)
UPDATE lx_sys_tenant t
SET session_version = session_version + 1
WHERE EXISTS (SELECT 1
              FROM lx_sys_role r
                     JOIN changed_roles c ON c.role_id = r.id
              WHERE r.tenant_id = t.id);
