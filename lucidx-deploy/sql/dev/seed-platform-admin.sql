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

-- 与基础种子保持一致，示例和扩展业务需要另行明确授权。
INSERT INTO lx_sys_role_resource (role_id, resource_id)
SELECT 20001, id
FROM lx_sys_resource
WHERE (
  id = 1000
  OR id BETWEEN 1100 AND 1104
  OR id BETWEEN 1200 AND 1212
  OR id BETWEEN 1300 AND 1304
  OR id BETWEEN 1400 AND 1403
  OR id BETWEEN 1500 AND 1503
  OR id BETWEEN 1600 AND 1606
  OR id BETWEEN 1700 AND 1703
  OR id BETWEEN 1800 AND 1817
  OR id BETWEEN 1820 AND 1827
  OR id BETWEEN 1830 AND 1834
  OR id BETWEEN 1840 AND 1852
  OR id BETWEEN 1860 AND 1886
  OR id BETWEEN 1900 AND 1921
  OR id BETWEEN 1930 AND 1932
  OR id BETWEEN 3000 AND 3003
  OR id BETWEEN 3100 AND 3103
  OR id BETWEEN 3200 AND 3203
  OR id BETWEEN 3300 AND 3301
)
ON CONFLICT DO NOTHING;

COMMIT;
