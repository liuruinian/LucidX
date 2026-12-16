-- =============================================================================
-- 平台租户种子（可重复执行）
--
-- 平台租户是登录入口、平台管理员与平台专属菜单的基础：主键固定为 1，
-- tenant_code=platform，tenant_type=PLATFORM（不可停用/删除）；
-- 普通企业租户按需在租户管理中创建，平台管理员账号见 dev/seed-platform-admin.sql。
-- =============================================================================

INSERT INTO lx_sys_tenant
(id, tenant_code, tenant_name, tenant_type, isolation_mode, status, session_version)
VALUES (1, 'platform', '平台租户', 'PLATFORM', 'ROW', 'ACTIVE', 0)
ON CONFLICT DO NOTHING;
