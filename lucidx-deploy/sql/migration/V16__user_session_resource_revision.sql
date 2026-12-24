-- 用户级令牌撤销与资源乐观并发版本。
-- session_version 仍负责租户级权限变更；user_session_version 只撤销单个用户。
ALTER TABLE lx_sys_user ADD COLUMN user_session_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE lx_sys_resource ADD COLUMN revision BIGINT NOT NULL DEFAULT 0;

COMMENT ON COLUMN lx_sys_user.user_session_version IS '用户会话版本；JWT uv 与此值比较，单用户变更不撤销同租户其他用户';
COMMENT ON COLUMN lx_sys_resource.revision IS '资源乐观并发版本；更新和删除必须携带读取时的版本';

-- 用户及关系变化只刷新派生权限快照，不递增租户 session_version。
CREATE TRIGGER lx_policy_user_insert AFTER INSERT ON lx_sys_user
REFERENCING NEW TABLE AS changed_after
FOR EACH STATEMENT EXECUTE FUNCTION lx_invalidate_policy_snapshot();

CREATE TRIGGER lx_policy_user_update AFTER UPDATE ON lx_sys_user
REFERENCING OLD TABLE AS changed_before NEW TABLE AS changed_after
FOR EACH STATEMENT EXECUTE FUNCTION lx_invalidate_policy_snapshot();

CREATE TRIGGER lx_policy_user_delete AFTER DELETE ON lx_sys_user
REFERENCING OLD TABLE AS changed_before
FOR EACH STATEMENT EXECUTE FUNCTION lx_invalidate_policy_snapshot();

CREATE TRIGGER lx_policy_user_truncate AFTER TRUNCATE ON lx_sys_user
FOR EACH STATEMENT EXECUTE FUNCTION lx_invalidate_policy_snapshot();

-- 历史数据存在重复路由时明确失败，禁止静默选择一条菜单。
DO $route_guard$
DECLARE
  duplicates TEXT;
BEGIN
  SELECT string_agg(distinct normalized, ', ' ORDER BY normalized)
  INTO duplicates
  FROM (
    SELECT lower(rtrim(btrim(route_path), '/')) AS normalized
    FROM lx_sys_resource
    WHERE resource_type = 'MENU'
      AND visible
      AND status = 'ACTIVE'
      AND route_path IS NOT NULL
      AND btrim(route_path) <> ''
    GROUP BY lower(rtrim(btrim(route_path), '/'))
    HAVING count(*) > 1
  ) repeated;

  IF duplicates IS NOT NULL THEN
    RAISE EXCEPTION '存在重复的活跃可见菜单路由，请先人工合并: %', duplicates;
  END IF;
END
$route_guard$;

CREATE UNIQUE INDEX uk_lx_resource_active_menu_route
ON lx_sys_resource (lower(rtrim(btrim(route_path), '/')))
WHERE resource_type = 'MENU'
  AND visible
  AND status = 'ACTIVE'
  AND route_path IS NOT NULL
  AND btrim(route_path) <> '';
