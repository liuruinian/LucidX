-- =============================================================================
-- V2：为 lx_sys_role 补齐审计列
--
-- 为什么单独一个迁移而不是改 V1：V1 已在云端 dev 库执行过（flyway_schema_history 有记录），
-- 改 V1 的校验和会让所有已部署环境启动失败。新增列一律走新版本脚本。
--
-- 背景：V1 里 tenant / user 都有 created_by/at、updated_by/at，角色表漏了；
-- 角色域（S3-7）的 DO 走统一审计填充，缺列会直接 bad SQL grammar。
-- =============================================================================

ALTER TABLE lx_sys_role
    ADD COLUMN IF NOT EXISTS created_by VARCHAR(64),
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ DEFAULT now(),
    ADD COLUMN IF NOT EXISTS updated_by VARCHAR(64),
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ DEFAULT now();

COMMENT ON COLUMN lx_sys_role.created_by IS '创建人：取自租户上下文（超管代入时为真实操作者）';
COMMENT ON COLUMN lx_sys_role.updated_at IS '最后修改时间：授权变更不写这里，授权是关系表快照';
