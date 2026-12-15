-- =============================================================================
-- LucidX v0.1 基线（设计 2.4 的七张表）
--
-- 约定：
--   * 主键 BIGINT 由应用侧雪花算法生成，不使用序列（多节点部署时序列是集中瓶颈）
--   * 逻辑删除统一 del_flag CHAR(1)，唯一约束一律写成「部分唯一索引」WHERE del_flag='0'
--     ——把 del_flag 塞进唯一键会导致同名记录只能删除一次
--   * 时间统一 timestamptz（带时区），避免跨时区租户看到错误时间
--   * 表名 lx_sys_*，关系表主键显式写死，不依赖环境默认
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. 租户
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_tenant
(
    id              BIGINT       PRIMARY KEY,
    tenant_code     VARCHAR(64)  NOT NULL,
    tenant_name     VARCHAR(128) NOT NULL,
    tenant_type     VARCHAR(16)  NOT NULL DEFAULT 'ENTERPRISE',
    isolation_mode  VARCHAR(16)  NOT NULL DEFAULT 'ROW',
    schema_name     VARCHAR(64),
    ds_key          VARCHAR(64),
    status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    expire_at       TIMESTAMPTZ,
    max_users       INT,
    session_version BIGINT       NOT NULL DEFAULT 0,
    created_by      VARCHAR(64),
    created_at      TIMESTAMPTZ           DEFAULT now(),
    updated_by      VARCHAR(64),
    updated_at      TIMESTAMPTZ           DEFAULT now(),
    del_flag        CHAR(1)      NOT NULL DEFAULT '0'
);

CREATE UNIQUE INDEX uk_lx_tenant_code ON lx_sys_tenant (tenant_code) WHERE del_flag = '0';

COMMENT ON TABLE lx_sys_tenant IS '租户；tenant_type=PLATFORM 表示平台租户，全局表不属于任何企业';
COMMENT ON COLUMN lx_sys_tenant.isolation_mode IS 'ROW/SCHEMA/DATASOURCE；v0.1 只实现 ROW';
COMMENT ON COLUMN lx_sys_tenant.session_version IS '会话版本：任何权限变更 +1，旧 JWT 的 tsv 不匹配即失效';
COMMENT ON COLUMN lx_sys_tenant.max_users IS 'NULL 表示回落到产品包额度（v0.1 不做产品包，仅保留字段）';

-- -----------------------------------------------------------------------------
-- 2. 用户（含 tenant_id，参与行级隔离）
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_user
(
    id            BIGINT       PRIMARY KEY,
    tenant_id     BIGINT       NOT NULL,
    username      VARCHAR(64)  NOT NULL,
    password_hash VARCHAR(128) NOT NULL,
    nickname      VARCHAR(64),
    email         VARCHAR(128),
    mobile        VARCHAR(32),
    status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_by    VARCHAR(64),
    created_at    TIMESTAMPTZ           DEFAULT now(),
    updated_by    VARCHAR(64),
    updated_at    TIMESTAMPTZ           DEFAULT now(),
    del_flag      CHAR(1)      NOT NULL DEFAULT '0'
);

CREATE UNIQUE INDEX uk_lx_user ON lx_sys_user (tenant_id, username) WHERE del_flag = '0';
CREATE INDEX idx_lx_user_tenant ON lx_sys_user (tenant_id);

COMMENT ON TABLE lx_sys_user IS '用户；同租户内用户名唯一，跨租户允许同名';
COMMENT ON COLUMN lx_sys_user.password_hash IS 'BCrypt 哈希，禁止存放明文或可逆加密';

-- -----------------------------------------------------------------------------
-- 3. 统一资源树（DIR / MENU / BUTTON / API 共一棵树）
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_resource
(
    id            BIGINT       PRIMARY KEY,
    parent_id     BIGINT       NOT NULL DEFAULT 0,
    resource_type VARCHAR(16)  NOT NULL,
    scope         VARCHAR(8)   NOT NULL,
    resource_code VARCHAR(128) NOT NULL,
    resource_name VARCHAR(128) NOT NULL,
    perms         VARCHAR(128),
    route_path    VARCHAR(256),
    component     VARCHAR(256),
    icon          VARCHAR(64),
    sort_no       INT          NOT NULL DEFAULT 0,
    visible       BOOLEAN      NOT NULL DEFAULT TRUE,
    http_method   VARCHAR(16),
    api_pattern   VARCHAR(256),
    status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    del_flag      CHAR(1)      NOT NULL DEFAULT '0'
);

CREATE UNIQUE INDEX uk_lx_resource_code ON lx_sys_resource (resource_code) WHERE del_flag = '0';
CREATE INDEX idx_lx_resource_parent ON lx_sys_resource (parent_id, sort_no);

COMMENT ON TABLE lx_sys_resource IS '统一资源树：菜单与接口权限共用一棵树，结构上不可能出现「有菜单无接口权限」';
COMMENT ON COLUMN lx_sys_resource.resource_type IS 'DIR/MENU/BUTTON/API';
COMMENT ON COLUMN lx_sys_resource.scope IS 'P=平台专属，T=租户可用';
COMMENT ON COLUMN lx_sys_resource.perms IS '权限标识；BUTTON 与 API 共用同一个字符串，保证按钮与接口不会对不上';
COMMENT ON COLUMN lx_sys_resource.api_pattern IS 'API 行的路径模板，如 GET /system/user/{id}';

-- -----------------------------------------------------------------------------
-- 4. 角色（含 tenant_id）
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_role
(
    id         BIGINT      PRIMARY KEY,
    tenant_id  BIGINT      NOT NULL,
    role_code  VARCHAR(64) NOT NULL,
    role_name  VARCHAR(64) NOT NULL,
    data_scope VARCHAR(16) NOT NULL DEFAULT 'SELF',
    protected  BOOLEAN     NOT NULL DEFAULT FALSE,
    status     VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    del_flag   CHAR(1)     NOT NULL DEFAULT '0'
);

CREATE UNIQUE INDEX uk_lx_role ON lx_sys_role (tenant_id, role_code) WHERE del_flag = '0';
CREATE INDEX idx_lx_role_tenant ON lx_sys_role (tenant_id);

COMMENT ON TABLE lx_sys_role IS '角色；同租户内 role_code 唯一';
COMMENT ON COLUMN lx_sys_role.data_scope IS 'ALL/SELF/DEPT/CUSTOM；v0.3 由数据权限引擎消费';
COMMENT ON COLUMN lx_sys_role.protected IS '受保护角色（如租户管理员）不允许删除或改编码';

-- -----------------------------------------------------------------------------
-- 5. 角色-资源（写时展开：父子节点全部落表，避免历史授权静默扩权）
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_role_resource
(
    role_id     BIGINT NOT NULL,
    resource_id BIGINT NOT NULL,
    PRIMARY KEY (role_id, resource_id)
);

CREATE INDEX idx_lx_role_resource_res ON lx_sys_role_resource (resource_id);

COMMENT ON TABLE lx_sys_role_resource IS '角色授权快照：写入时把选中节点的子孙一并展开，运行时不递归';

-- -----------------------------------------------------------------------------
-- 6. 用户-角色
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_user_role
(
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, role_id)
);

CREATE INDEX idx_lx_user_role_role ON lx_sys_user_role (role_id);

COMMENT ON TABLE lx_sys_user_role IS '用户角色绑定';

-- -----------------------------------------------------------------------------
-- 7. 企业权限池（运行时鉴权的上限来源；产品包在 v1.0 批量灌入）
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_tenant_resource
(
    tenant_id    BIGINT      NOT NULL,
    resource_id  BIGINT      NOT NULL,
    grant_source VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    PRIMARY KEY (tenant_id, resource_id)
);

CREATE INDEX idx_lx_tenant_resource_res ON lx_sys_tenant_resource (resource_id);

COMMENT ON TABLE lx_sys_tenant_resource IS '企业权限池：租户可用的资源上限，角色授权不得超出池子';
COMMENT ON COLUMN lx_sys_tenant_resource.grant_source IS 'MANUAL/PACKAGE；产品包（v1.0）写入时标记 PACKAGE，便于换订时精确回收';
