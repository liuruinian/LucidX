-- 安装维护命令，不在启动或定时任务中重建大表。仅由表所有者在维护窗口调用。
-- 历史与迟到事件使用原表作为默认分区，后续月份按 UTC 分区。event_id 全局去重仍由 receipt 主键保证。
CREATE PROCEDURE lx_prepare_audit_partitions(minimum_rows INTEGER DEFAULT 10000000, months_ahead INTEGER DEFAULT 3)
LANGUAGE plpgsql
SECURITY INVOKER
SET search_path FROM CURRENT
SET timezone TO 'UTC'
SET lock_timeout TO '5s'
AS $maintenance$
DECLARE
  original REGCLASS := 'lx_sys_audit_event'::regclass;
  kind "char";
  month_from TIMESTAMPTZ;
  month_to TIMESTAMPTZ;
  child_name TEXT;
  child REGCLASS;
  permission RECORD;
BEGIN
  IF minimum_rows IS NULL OR minimum_rows < 1 OR months_ahead IS NULL OR months_ahead NOT BETWEEN 1 AND 12 THEN
    RAISE EXCEPTION 'invalid audit partition options';
  END IF;
  SELECT relkind INTO kind FROM pg_catalog.pg_class
    WHERE oid = original AND relowner = current_user::regrole AND relnamespace = current_schema()::regnamespace;
  IF kind IS NULL OR kind NOT IN ('r', 'p') THEN
    RAISE EXCEPTION 'audit partition maintenance requires the table owner and original schema';
  END IF;

  IF kind = 'r' AND NOT EXISTS (SELECT 1 FROM lx_sys_audit_event OFFSET minimum_rows - 1 LIMIT 1) THEN
    RETURN;
  END IF;
  LOCK TABLE lx_sys_audit_event IN ACCESS EXCLUSIVE MODE;
  IF original <> to_regclass('lx_sys_audit_event') THEN
    RAISE EXCEPTION 'audit relation changed during lock acquisition';
  END IF;

  IF kind = 'r' THEN
    -- 依赖原表 OID 的视图、外键、安全策略等需单独评审，不允许改名后静默留在旧表。
    IF EXISTS (SELECT FROM pg_class WHERE oid = original AND (relrowsecurity OR relforcerowsecurity OR relispartition))
      OR EXISTS (SELECT FROM pg_rewrite r JOIN pg_depend d ON d.objid = r.oid
                  WHERE d.classid = 'pg_rewrite'::regclass AND d.refobjid = original)
      OR EXISTS (SELECT FROM pg_constraint WHERE confrelid = original OR (conrelid = original AND contype = 'f'))
      OR EXISTS (SELECT FROM pg_trigger WHERE tgrelid = original AND NOT tgisinternal)
      OR EXISTS (SELECT FROM pg_attribute WHERE attrelid = original AND attacl IS NOT NULL)
      OR EXISTS (SELECT FROM pg_publication_rel WHERE prrelid = original)
      OR EXISTS (SELECT FROM pg_inherits WHERE inhparent = original OR inhrelid = original) THEN
      RAISE EXCEPTION 'review audit table dependencies before partitioning';
    END IF;

    ALTER TABLE lx_sys_audit_event RENAME TO lx_sys_audit_event_legacy;
    CREATE TABLE lx_sys_audit_event (
      LIKE lx_sys_audit_event_legacy INCLUDING DEFAULTS INCLUDING CONSTRAINTS,
      UNIQUE (event_id, occurred_at)
    ) PARTITION BY RANGE (occurred_at);
    CREATE INDEX ON lx_sys_audit_event (tenant_id, occurred_at DESC, event_id);
    CREATE INDEX ON lx_sys_audit_event (tenant_id, occurred_at DESC, event_id DESC);
    CREATE INDEX ON lx_sys_audit_event (tenant_id, operation, occurred_at DESC, event_id DESC);
    CREATE INDEX ON lx_sys_audit_event (occurred_at DESC, event_id DESC);
    CREATE INDEX ON lx_sys_audit_event (operation, occurred_at DESC);
    CREATE INDEX ON lx_sys_audit_event (received_at);
    ALTER TABLE lx_sys_audit_event ATTACH PARTITION lx_sys_audit_event_legacy DEFAULT;

    -- 复制显式表权限。自定义默认授权可能放宽父表或未来子表的读写范围，先中止并要求单独评审。
    IF EXISTS (SELECT FROM pg_class c, LATERAL aclexplode(c.relacl) a
               WHERE c.oid = 'lx_sys_audit_event'::regclass AND a.grantee <> c.relowner) THEN
      RAISE EXCEPTION 'review default privileges before audit partitioning';
    END IF;
    FOR permission IN
      SELECT a.* FROM pg_class c, LATERAL aclexplode(c.relacl) a
        WHERE c.oid = original AND a.grantee <> c.relowner
    LOOP
      IF permission.grantee = 0 THEN
        RAISE EXCEPTION 'review public grants on audit table';
      END IF;
      EXECUTE format('GRANT %s ON TABLE lx_sys_audit_event TO %I %s',
                     permission.privilege_type, pg_get_userbyid(permission.grantee),
                     CASE WHEN permission.is_grantable THEN 'WITH GRANT OPTION' ELSE '' END);
    END LOOP;
  END IF;

  FOR offset_month IN 1..months_ahead LOOP
    month_from := date_trunc('month', now()) + make_interval(months => offset_month);
    month_to := month_from + interval '1 month';
    child_name := 'lx_sys_audit_event_' || to_char(month_from, 'YYYYMM');
    child := to_regclass(format('%I.%I', current_schema(), child_name));
    IF child IS NULL THEN
      EXECUTE format('CREATE TABLE %I PARTITION OF lx_sys_audit_event FOR VALUES FROM (%L) TO (%L)',
                     child_name, month_from, month_to);
      IF EXISTS (SELECT FROM pg_class c, LATERAL aclexplode(c.relacl) a
                 WHERE c.oid = to_regclass(child_name) AND a.grantee <> c.relowner) THEN
        RAISE EXCEPTION 'review default privileges on audit partition';
      END IF;
    ELSIF NOT EXISTS (SELECT FROM pg_inherits
                      WHERE inhparent = 'lx_sys_audit_event'::regclass AND inhrelid = child) THEN
      RAISE EXCEPTION 'audit partition name collision';
    END IF;
  END LOOP;
END;
$maintenance$;

REVOKE ALL ON PROCEDURE lx_prepare_audit_partitions(INTEGER, INTEGER) FROM PUBLIC;
