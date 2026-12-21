-- 仅用于 verify_extensions.py 的临时 PostgreSQL。没有实际网关 AK/SK。
\set ON_ERROR_STOP on
BEGIN;
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM lx_sys_tenant WHERE id = 2 AND tenant_code = 'fixture')
      OR NOT EXISTS (SELECT 1 FROM lx_sys_user WHERE id = 10002 AND tenant_id = 2)
      OR (SELECT count(*) FROM lx_sys_resource WHERE resource_code IN
            ('extension:workflow', 'extension:report', 'extension:rule', 'extension:integration')) <> 4 THEN
    RAISE EXCEPTION 'fresh isolated extension stack required';
  END IF;
END;
$$;

-- 企业管理员可写、可查看脱敏值，测试租户不授予邮箱原文权限。
INSERT INTO lx_sys_tenant_resource(tenant_id, resource_id)
SELECT 2, id FROM lx_sys_resource
WHERE (id BETWEEN 110000 AND 110099 OR id BETWEEN 120000 AND 120099
    OR id BETWEEN 130000 AND 130099 OR id BETWEEN 140000 AND 140099)
  AND id <> 120007 AND scope = 'T' AND status = 'ACTIVE';
INSERT INTO lx_sys_role_resource(role_id, resource_id)
SELECT 20002, resource_id FROM lx_sys_tenant_resource WHERE tenant_id = 2 AND resource_id >= 110000;

INSERT INTO lx_sys_user(id, tenant_id, username, password_hash, nickname)
SELECT 10005, 2, 'reviewer', password_hash, '审批员' FROM lx_sys_user WHERE id = 10002;
INSERT INTO lx_sys_role(id, tenant_id, role_code, role_name, data_scope)
VALUES (20005, 2, 'REVIEWER', '审批员', 'SELF');
INSERT INTO lx_sys_user_role(user_id, role_id) VALUES (10005, 20005);
INSERT INTO lx_sys_role_resource(role_id, resource_id)
SELECT 20005, id FROM lx_sys_resource WHERE id IN (110001, 110004, 110020, 110024, 110025);

INSERT INTO apisix_ak_custom_binds (
  id, tenant_id, customer_code, customer_name, app_key, secret_key, user_id, bind_status, sync_status
)
VALUES (9410, 2, 'test-9410', '测试接入方', 'bound-consumer', 'AK:disabled', 10002, 1, 'SYNCED');
COMMIT;
