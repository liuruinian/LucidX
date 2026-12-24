-- 连续轮换需要保留多个尚未回退的密文修订；回退按 bind_id 取最新一条。
DROP INDEX ux_apikey_secret_revision_active;

CREATE INDEX idx_apikey_secret_revision_active_bind
  ON lx_sys_apikey_secret_revision (bind_id, id DESC)
  WHERE rolled_back_at IS NULL;
