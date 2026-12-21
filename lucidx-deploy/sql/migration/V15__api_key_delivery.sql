-- 只在已经隔离的绑定行上存储期望操作和租约。旧记录保留原凭证，仅校准标签。
ALTER TABLE apisix_ak_custom_binds
    ADD COLUMN sync_action VARCHAR(16) NOT NULL DEFAULT 'LABELS',
    ADD COLUMN sync_owner VARCHAR(36),
    ADD COLUMN sync_until TIMESTAMPTZ,
    ADD COLUMN sync_dirty BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT ck_apisix_sync_action CHECK (sync_action IN ('LABELS', 'CREDENTIAL', 'DELETE')),
    ADD CONSTRAINT ck_apisix_sync_pair CHECK ((sync_owner IS NULL) = (sync_until IS NULL)),
    ADD CONSTRAINT ck_apisix_delete_disabled CHECK (sync_action <> 'DELETE' OR status = 0);

COMMENT ON COLUMN apisix_ak_custom_binds.sync_action IS '待完成的标签、凭证或删除操作';
COMMENT ON COLUMN apisix_ak_custom_binds.sync_owner IS '当前领取者的随机标识，防止过期任务确认新任务';
COMMENT ON COLUMN apisix_ak_custom_binds.sync_until IS '按数据库时间判断的领取截止时间';
COMMENT ON COLUMN apisix_ak_custom_binds.sync_dirty IS '投递中发生的用户、租户或路由权限变更，完成后再次校准';
