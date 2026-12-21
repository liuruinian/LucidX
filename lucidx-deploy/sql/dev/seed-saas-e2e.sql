-- 只用于 run_local_stack.py 新建的临时数据库。必须有本次运行的企业测试账号。
\set ON_ERROR_STOP on
BEGIN;
INSERT INTO lx_sys_user(id, tenant_id, username, password_hash, nickname)
SELECT 10004, 1, 'provisioner', u.password_hash, '交付操作员'
FROM lx_sys_user u
JOIN lx_sys_tenant t ON t.id = u.tenant_id
WHERE t.id = 2 AND t.tenant_code = 'fixture' AND u.id = 10002;

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM lx_sys_tenant WHERE id = 2 AND tenant_code = 'fixture')
      OR NOT EXISTS (SELECT 1 FROM lx_sys_user WHERE id = 10004 AND username = 'provisioner') THEN
    RAISE EXCEPTION 'isolated fixture operator required';
  END IF;
END;
$$;

INSERT INTO lx_sys_role(id, tenant_id, role_code, role_name, data_scope)
VALUES (20004, 1, 'PROVISIONER', '交付操作员', 'ALL');
INSERT INTO lx_sys_user_role(user_id, role_id) VALUES (10004, 20004);
INSERT INTO lx_sys_role_resource(role_id, resource_id)
SELECT 20004, id FROM lx_sys_resource
WHERE id IN (1000, 1100, 1101, 1104, 1800, 1802, 1881, 3600, 3601, 3610, 3611);

INSERT INTO lx_sys_product_package(id, package_code, package_name)
VALUES (30004, 'saas_test', '文件与通知验收包');
INSERT INTO lx_sys_product_package_resource(package_id, resource_id)
SELECT 30004, id FROM lx_sys_resource
WHERE scope = 'T' AND (id = 1000 OR id BETWEEN 3400 AND 3511);

-- 企业测试账号仅能读取掩码。显式排除原文，不对其他套餐和管理员授权。
INSERT INTO lx_sys_tenant_resource(tenant_id, resource_id)
SELECT 2, id FROM lx_sys_resource
WHERE id BETWEEN 100000 AND 100015 AND id <> 100009 AND scope = 'T';
INSERT INTO lx_sys_role_resource(role_id, resource_id)
SELECT 20002, resource_id FROM lx_sys_tenant_resource
WHERE tenant_id = 2 AND resource_id BETWEEN 100000 AND 100015 AND resource_id <> 100009;
COMMIT;
