-- Only run through run_load.py in a disposable database started by run_local_stack.
BEGIN;
INSERT INTO lx_sys_tenant(id, tenant_code, tenant_name) VALUES (3, 'quiet', '低流量租户');
INSERT INTO lx_sys_user(id, tenant_id, username, password_hash, nickname)
SELECT 10003, 3, 'admin', password_hash, '低流量管理员' FROM lx_sys_user WHERE id=10002;
INSERT INTO lx_sys_tenant_resource (tenant_id, resource_id)
SELECT 3, resource_id FROM lx_sys_tenant_resource WHERE tenant_id=2;
INSERT INTO lx_sys_role(id, tenant_id, role_code, role_name, data_scope, protected)
VALUES (20003, 3, 'TENANT_ADMIN', '低流量管理员', 'ALL', true);
INSERT INTO lx_sys_role_resource (role_id, resource_id)
SELECT 20003, resource_id FROM lx_sys_tenant_resource WHERE tenant_id=3;
INSERT INTO lx_sys_user_role (user_id, role_id) VALUES (10003, 20003);

-- 900 and 100 exportable synthetic records, distinct between tenants.
INSERT INTO lx_sys_user (id, tenant_id, username, nickname, email, mobile, password_hash, status)
SELECT 100000+i, CASE WHEN i<=900 THEN 2 ELSE 3 END, 'bench_'||i,
       CASE WHEN i<=900 THEN 'hot' ELSE 'cold' END || repeat('数据', 28),
       'sample'||i||'@example.invalid', '10000000000', 'locked', 'DISABLED'
FROM generate_series(1,1000) i;
INSERT INTO lx_sys_resource (id, parent_id, resource_type, scope, resource_code, resource_name, visible)
SELECT 500000+i, 1000, 'BUTTON', 'T', 'bench:resource:'||i, '测试资源'||i, false
FROM generate_series(1,1024) i;
INSERT INTO lx_sys_tenant_resource(tenant_id, resource_id)
SELECT 2, 500000+i FROM generate_series(1,1024) i;
INSERT INTO lx_sys_role (id, tenant_id, role_code, role_name, data_scope)
SELECT 30000+i, 2, 'BENCH_'||i, '测试角色'||i, 'SELF' FROM generate_series(1,32) i;
INSERT INTO lx_sys_user_role(user_id, role_id)
SELECT 10002, 30000+i FROM generate_series(1,32) i;
INSERT INTO lx_sys_role_resource(role_id, resource_id)
SELECT 30000+i, r.resource_id FROM generate_series(1,32) i
CROSS JOIN lx_sys_tenant_resource r WHERE r.tenant_id=2 AND
    (r.resource_id < 500000 OR (r.resource_id-500001) / 32 = i-1);

WITH events AS MATERIALIZED (
  SELECT gen_random_uuid() AS id, CASE WHEN i%10=0 THEN 3 ELSE 2 END AS tid,
         CASE WHEN i<=100 THEN 'bench.burst' ELSE 'bench.history' END AS op,
         now() - i * interval '1 second' AS ts
    FROM generate_series(1,50000) i
)
INSERT INTO lx_sys_audit_event(event_id, tenant_id, source, operation, outcome, event_json, occurred_at)
SELECT id, tid, 'SYSTEM', op, 'SUCCESS',
       jsonb_build_object('eventId', id, 'tenantId', tid, 'source', 'SYSTEM', 'actorKind', 'USER',
         'actorId', (10000+tid)::text, 'operation', op, 'targetType', 'BENCH', 'outcome', 'SUCCESS',
         'occurredAt', ts, 'metadata', '{}'::jsonb), ts FROM events;
COMMIT;
ANALYZE;
