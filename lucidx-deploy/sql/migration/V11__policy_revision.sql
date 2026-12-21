-- session_version 决定令牌有效性。policy_revision 仅使派生快照失效，事务回滚时一同撤回。
ALTER TABLE lx_sys_tenant ADD COLUMN policy_revision UUID;
ALTER TABLE lx_sys_tenant ALTER COLUMN policy_revision SET DEFAULT gen_random_uuid();
UPDATE lx_sys_tenant SET policy_revision = gen_random_uuid();
ALTER TABLE lx_sys_tenant ALTER COLUMN policy_revision SET NOT NULL;

-- 按语句收集受影响租户。批量授权、清理或种子导入时，每个租户只更新一次。
CREATE FUNCTION lx_invalidate_policy_snapshot() RETURNS trigger
LANGUAGE plpgsql AS $policy$
DECLARE
  changes TEXT;
  affected TEXT;
  assignment TEXT := 'policy_revision = gen_random_uuid()';
BEGIN
  IF TG_OP = 'TRUNCATE' THEN
    EXECUTE format('UPDATE %I.lx_sys_tenant SET policy_revision = gen_random_uuid()', TG_TABLE_SCHEMA);
    RETURN NULL;
  END IF;

  changes := CASE TG_OP
    WHEN 'INSERT' THEN 'SELECT * FROM changed_after'
    WHEN 'DELETE' THEN 'SELECT * FROM changed_before'
    WHEN 'UPDATE' THEN 'SELECT * FROM changed_before UNION ALL SELECT * FROM changed_after'
  END;

  IF TG_TABLE_NAME = 'lx_sys_role_resource' THEN
    affected := format(
      'SELECT r.tenant_id FROM (%s) c JOIN %I.lx_sys_role r ON r.id = c.role_id',
      changes, TG_TABLE_SCHEMA
    );
  ELSIF TG_TABLE_NAME = 'lx_sys_user_role' THEN
    affected := format(
      'SELECT u.tenant_id FROM (%s) c JOIN %I.lx_sys_user u ON u.id = c.user_id',
      changes, TG_TABLE_SCHEMA
    );
  ELSIF TG_TABLE_NAME = 'lx_sys_resource' THEN
    -- 资源状态或权限码变更会直接影响已签发令牌，名称、图标等展示更新不踢用户下线。
    IF TG_OP = 'UPDATE' THEN
      changes := 'SELECT a.id FROM changed_after a JOIN changed_before b USING (id)
                  WHERE (a.status, a.perms, a.scope) IS DISTINCT FROM (b.status, b.perms, b.scope)';
    END IF;
    affected := format(
      'SELECT r.tenant_id FROM (%s) c
       JOIN %I.lx_sys_role_resource rr ON rr.resource_id = c.id
       JOIN %I.lx_sys_role r ON r.id = rr.role_id',
      changes, TG_TABLE_SCHEMA, TG_TABLE_SCHEMA
    );
    assignment := assignment || ', session_version = session_version + 1';
  ELSE
    affected := format('SELECT c.tenant_id FROM (%s) c', changes);
  END IF;

  -- 表名只取自触发器元数据，语句片段全部由上面的常量组成。
  EXECUTE format(
    'UPDATE %I.lx_sys_tenant SET %s WHERE id IN (%s)',
    TG_TABLE_SCHEMA, assignment, affected
  );
  RETURN NULL;
END
$policy$;

DO $install$
DECLARE
  relation TEXT;
BEGIN
  FOREACH relation IN ARRAY ARRAY[
    'lx_sys_role', 'lx_sys_role_resource', 'lx_sys_user_role', 'lx_sys_tenant_resource',
    'lx_sys_resource', 'lx_sys_organization', 'lx_sys_department', 'lx_sys_user_department',
    'lx_sys_role_scope_organization', 'lx_sys_role_scope_department'
  ] LOOP
    EXECUTE format(
      'CREATE TRIGGER lx_policy_insert AFTER INSERT ON %I REFERENCING NEW TABLE AS changed_after
       FOR EACH STATEMENT EXECUTE FUNCTION lx_invalidate_policy_snapshot()', relation
    );
    EXECUTE format(
      'CREATE TRIGGER lx_policy_update AFTER UPDATE ON %I
       REFERENCING OLD TABLE AS changed_before NEW TABLE AS changed_after
       FOR EACH STATEMENT EXECUTE FUNCTION lx_invalidate_policy_snapshot()', relation
    );
    EXECUTE format(
      'CREATE TRIGGER lx_policy_delete AFTER DELETE ON %I REFERENCING OLD TABLE AS changed_before
       FOR EACH STATEMENT EXECUTE FUNCTION lx_invalidate_policy_snapshot()', relation
    );
    EXECUTE format(
      'CREATE TRIGGER lx_policy_truncate AFTER TRUNCATE ON %I
       FOR EACH STATEMENT EXECUTE FUNCTION lx_invalidate_policy_snapshot()', relation
    );
  END LOOP;
END
$install$;
