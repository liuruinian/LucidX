-- =============================================================================
-- 开发/演示环境引导数据：平台管理员账号（S3-9 登录链路验证用）
--
-- ⚠ 仅用于 dev：密码为公开的 Passw0rd!，部署到任何非本机环境前必须修改。
-- 依赖 Flyway 种子 R__tenant_seed.sql 已初始化平台租户（id=1, tenant_code=platform）。
-- 执行：psql -h <host> -U postgres -d lucidx -f seed-platform-admin.sql
-- =============================================================================

-- 平台管理员用户（id 固定，便于文档与验收脚本引用）
INSERT INTO lx_sys_user (id, tenant_id, username, password_hash, nickname, status)
VALUES (10001, 1, 'admin',
        '$2a$10$AzKlS/HhakApQ5a./WE0aebufzlJeMNIgxNLOF72xOe0Jv9ssmeE6', '平台管理员', 'ACTIVE')
ON CONFLICT (id) DO UPDATE SET password_hash = EXCLUDED.password_hash,
                               status        = 'ACTIVE';

-- 受保护角色：平台管理员
INSERT INTO lx_sys_role (id, tenant_id, role_code, role_name, data_scope, protected, status)
VALUES (20001, 1, 'ROLE_ADMIN', '平台管理员', 'ALL', TRUE, 'ACTIVE')
ON CONFLICT (id) DO NOTHING;

-- 用户-角色绑定
INSERT INTO lx_sys_user_role (user_id, role_id)
VALUES (10001, 20001)
ON CONFLICT DO NOTHING;

-- 角色授权：平台管理员拥有全部资源（菜单写时展开后的完整快照）
INSERT INTO lx_sys_role_resource (role_id, resource_id)
SELECT 20001, id
FROM lx_sys_resource
ON CONFLICT DO NOTHING;
