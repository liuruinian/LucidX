-- =============================================================================
-- 开发/演示环境引导数据：平台管理员账号（仅限隔离的本地环境）
--
-- 使用 psql 16，从环境变量 LX_DEV_ADMIN_PASSWORD 读取临时口令。再次执行会重置口令。
-- 依赖 Flyway 种子 R__tenant_seed.sql 已初始化平台租户（id=1, tenant_code=platform）。
-- 执行：psql -h <host> -U postgres -d lucidx -f seed-platform-admin.sql
-- =============================================================================

\set ON_ERROR_STOP on
\getenv dev_password LX_DEV_ADMIN_PASSWORD
BEGIN;
CREATE EXTENSION IF NOT EXISTS pgcrypto;
-- 空口令、过短口令与超过 bcrypt 上限的口令均使事务失败。
SELECT octet_length(:'dev_password') BETWEEN 12 AND 72 AS valid_password \gset
\if :valid_password
\else
  DO $$ BEGIN RAISE EXCEPTION 'LX_DEV_ADMIN_PASSWORD must be 12..72 bytes'; END $$;
\endif

-- 平台管理员用户（id 固定，便于文档与验收脚本引用）
INSERT INTO lx_sys_user (id, tenant_id, username, password_hash, nickname, status)
VALUES (10001, 1, 'admin',
        crypt(:'dev_password', gen_salt('bf', 10)), '平台管理员', 'ACTIVE')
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

COMMIT;
