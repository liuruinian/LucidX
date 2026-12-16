-- =============================================================================
-- LucidX v0.1 最终基线（单脚本）
--
-- 由历史 V1~V6 增量迁移合并而来：包含租户/用户/资源/角色/关系表、字典双表与
-- API-Key/APISIX 三表；直接采用最终口径，开发库已是最新结构，增量脚本已舍弃。
--
-- 约定：
--   * 主键 BIGINT 由应用侧雪花算法生成，不使用序列（多节点部署时序列是集中瓶颈）
--   * 统一物理删除，不含 del_flag；唯一索引直接建为普通唯一索引，删除后编码可复用
--   * 时间统一 timestamptz（带时区），避免跨时区租户看到错误时间
--   * 表名 lx_sys_* / apisix_*，关系表主键显式写死，不依赖环境默认
--   * 不含 tenant_id 的全局/关系表必须同步加入 lucidx.tenant.ignore-tables
--   * 该基线一旦部署即不可再改，后续变更一律追加 V2__xxx.sql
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
    updated_at      TIMESTAMPTZ           DEFAULT now()
);

CREATE UNIQUE INDEX uk_lx_tenant_code ON lx_sys_tenant (tenant_code);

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
    updated_at    TIMESTAMPTZ           DEFAULT now()
);

CREATE UNIQUE INDEX uk_lx_user ON lx_sys_user (tenant_id, username);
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
    status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE'
);

CREATE UNIQUE INDEX uk_lx_resource_code ON lx_sys_resource (resource_code);
CREATE INDEX idx_lx_resource_parent ON lx_sys_resource (parent_id, sort_no);

COMMENT ON TABLE lx_sys_resource IS '统一资源树：菜单与接口权限共用一棵树，结构上不可能出现「有菜单无接口权限」';
COMMENT ON COLUMN lx_sys_resource.resource_type IS 'DIR/MENU/BUTTON/API';
COMMENT ON COLUMN lx_sys_resource.scope IS 'P=平台专属，T=租户可用';
COMMENT ON COLUMN lx_sys_resource.perms IS '权限标识；BUTTON 与 API 共用同一个字符串，保证按钮与接口不会对不上';
COMMENT ON COLUMN lx_sys_resource.api_pattern IS 'API 行的路径模板，如 GET /system/user/{id}';

-- -----------------------------------------------------------------------------
-- 4. 角色（含 tenant_id 与审计列）
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_role
(
    id          BIGINT      PRIMARY KEY,
    tenant_id   BIGINT      NOT NULL,
    role_code   VARCHAR(64) NOT NULL,
    role_name   VARCHAR(64) NOT NULL,
    data_scope  VARCHAR(16) NOT NULL DEFAULT 'SELF',
    protected   BOOLEAN     NOT NULL DEFAULT FALSE,
    status      VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_by  VARCHAR(64),
    created_at  TIMESTAMPTZ          DEFAULT now(),
    updated_by  VARCHAR(64),
    updated_at  TIMESTAMPTZ          DEFAULT now()
);

CREATE UNIQUE INDEX uk_lx_role ON lx_sys_role (tenant_id, role_code);
CREATE INDEX idx_lx_role_tenant ON lx_sys_role (tenant_id);

COMMENT ON TABLE lx_sys_role IS '角色；同租户内 role_code 唯一';
COMMENT ON COLUMN lx_sys_role.data_scope IS 'ALL/SELF/DEPT/CUSTOM；v0.3 由数据权限引擎消费';
COMMENT ON COLUMN lx_sys_role.protected IS '受保护角色（如租户管理员）不允许删除或改编码';
COMMENT ON COLUMN lx_sys_role.created_by IS '创建人：取自租户上下文（超管代入时为真实操作者）';
COMMENT ON COLUMN lx_sys_role.updated_at IS '最后修改时间：授权变更不写这里，授权是关系表快照';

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

-- -----------------------------------------------------------------------------
-- 8. 全局字典类型（无 tenant_id，已在 ignore-tables 中）
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_dict_type
(
    id          BIGINT       PRIMARY KEY,
    type_code   VARCHAR(64)  NOT NULL,
    type_name   VARCHAR(128) NOT NULL,
    description VARCHAR(255),
    system_flag BOOLEAN      NOT NULL DEFAULT FALSE,
    status      VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_by  VARCHAR(64),
    created_at  TIMESTAMPTZ           DEFAULT now(),
    updated_by  VARCHAR(64),
    updated_at  TIMESTAMPTZ           DEFAULT now()
);

CREATE UNIQUE INDEX uk_lx_dict_type_code ON lx_sys_dict_type (type_code);
CREATE INDEX idx_lx_dict_type_status ON lx_sys_dict_type (status, type_code);

COMMENT ON TABLE lx_sys_dict_type IS '全局字典类型；所有租户共享，由平台统一维护';
COMMENT ON COLUMN lx_sys_dict_type.type_code IS '类型编码：小写字母开头，仅含小写字母/数字/下划线';
COMMENT ON COLUMN lx_sys_dict_type.system_flag IS '系统内置类型：不可删除、不可改编码';

-- -----------------------------------------------------------------------------
-- 9. 全局字典项（无 tenant_id，已在 ignore-tables 中）
-- -----------------------------------------------------------------------------
CREATE TABLE lx_sys_dict_item
(
    id         BIGINT       PRIMARY KEY,
    type_code  VARCHAR(64)  NOT NULL,
    label      VARCHAR(128) NOT NULL,
    value      VARCHAR(128) NOT NULL,
    sort_no    INT          NOT NULL DEFAULT 0,
    status     VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    remark     VARCHAR(255),
    created_by VARCHAR(64),
    created_at TIMESTAMPTZ           DEFAULT now(),
    updated_by VARCHAR(64),
    updated_at TIMESTAMPTZ           DEFAULT now()
);

CREATE UNIQUE INDEX uk_lx_dict_item_type_value ON lx_sys_dict_item (type_code, value);
CREATE INDEX idx_lx_dict_item_type ON lx_sys_dict_item (type_code, sort_no);
CREATE INDEX idx_lx_dict_item_status ON lx_sys_dict_item (status);

COMMENT ON TABLE lx_sys_dict_item IS '全局字典项；同一类型下 value 唯一';
COMMENT ON COLUMN lx_sys_dict_item.type_code IS '所属字典类型编码';
COMMENT ON COLUMN lx_sys_dict_item.value IS '字典实际值；系统内置字典项不可修改';

-- -----------------------------------------------------------------------------
-- 10. API-Key 绑定（带 tenant_id，纳入租户拦截器）
-- -----------------------------------------------------------------------------
CREATE TABLE apisix_ak_custom_binds
(
    id              BIGINT       PRIMARY KEY,
    tenant_id       BIGINT       NOT NULL,
    customer_code   VARCHAR(64)  NOT NULL,
    customer_name   VARCHAR(128) NOT NULL,
    customer_type   VARCHAR(32)  NOT NULL DEFAULT '',
    contact_person  VARCHAR(64)  NOT NULL DEFAULT '',
    contact_phone   VARCHAR(32)  NOT NULL DEFAULT '',
    contact_email   VARCHAR(128) NOT NULL DEFAULT '',
    region          VARCHAR(64)  NOT NULL DEFAULT '',
    app_key         VARCHAR(128) NOT NULL,
    secret_key      TEXT         NOT NULL,
    user_id         BIGINT,
    bind_status     SMALLINT     NOT NULL DEFAULT 0,
    bind_time       TIMESTAMPTZ,
    unbind_time     TIMESTAMPTZ,
    bind_by         VARCHAR(64)  NOT NULL DEFAULT '',
    status          SMALLINT     NOT NULL DEFAULT 1,
    sync_status     VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    sync_message    VARCHAR(500),
    last_sync_at    TIMESTAMPTZ,
    remark          VARCHAR(500) NOT NULL DEFAULT '',
    ext_json        JSONB,
    created_by      VARCHAR(64),
    created_at      TIMESTAMPTZ  DEFAULT now(),
    updated_by      VARCHAR(64),
    updated_at      TIMESTAMPTZ  DEFAULT now(),
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_apisix_app_key CHECK (app_key ~ '^[A-Za-z0-9._:@-]{1,128}$'),
    CONSTRAINT ck_apisix_bind_status CHECK (bind_status IN (0, 1)),
    CONSTRAINT ck_apisix_binding CHECK ((bind_status = 0 AND user_id IS NULL) OR (bind_status = 1 AND user_id IS NOT NULL)),
    CONSTRAINT ck_apisix_ext CHECK (ext_json IS NULL OR (jsonb_typeof(ext_json) = 'object' AND octet_length(ext_json::text) <= 8192)),
    CONSTRAINT ck_apisix_secret CHECK (secret_key LIKE 'AK:%'),
    CONSTRAINT ck_apisix_status CHECK (status IN (0, 1)),
    CONSTRAINT ck_apisix_sync_status CHECK (sync_status IN ('PENDING', 'SYNCED', 'FAILED')),
    CONSTRAINT ck_apisix_version CHECK (version >= 0)
);

CREATE UNIQUE INDEX uk_apisix_app_key ON apisix_ak_custom_binds (app_key);
CREATE UNIQUE INDEX uk_apisix_customer_tenant ON apisix_ak_custom_binds (tenant_id, customer_code);
CREATE INDEX idx_apisix_binding ON apisix_ak_custom_binds (tenant_id, bind_status, status);
CREATE INDEX idx_apisix_tenant ON apisix_ak_custom_binds (tenant_id);
CREATE INDEX idx_apisix_user ON apisix_ak_custom_binds (user_id);

COMMENT ON TABLE apisix_ak_custom_binds IS 'APISIX HMAC 客户身份绑定；APISIX 侧 Consumer/HMAC 凭证由本系统同步维护；本表不参与验签';
COMMENT ON COLUMN apisix_ak_custom_binds.id IS '主键ID';
COMMENT ON COLUMN apisix_ak_custom_binds.tenant_id IS '认证上下文确定的归属租户，创建后不可修改';
COMMENT ON COLUMN apisix_ak_custom_binds.customer_code IS '客户编码，同租户唯一，物理删除后可复用';
COMMENT ON COLUMN apisix_ak_custom_binds.app_key IS 'APISIX HMAC credential username/keyId；全局唯一，物理删除后可复用';
COMMENT ON COLUMN apisix_ak_custom_binds.secret_key IS 'AES-GCM 密文副本，禁止查询输出或写入授权缓存';
COMMENT ON COLUMN apisix_ak_custom_binds.user_id IS '绑定的同租户用户 ID，NULL 表示未绑定';
COMMENT ON COLUMN apisix_ak_custom_binds.bind_status IS '0 未绑定，1 已绑定同租户正常用户';
COMMENT ON COLUMN apisix_ak_custom_binds.status IS '1 启用，0 禁用；默认启用但未绑定不能访问';
COMMENT ON COLUMN apisix_ak_custom_binds.ext_json IS '最多 8192 字节的 JSON 对象，不参与授权';
COMMENT ON COLUMN apisix_ak_custom_binds.version IS '乐观锁版本，所有修改使用条件更新';

-- -----------------------------------------------------------------------------
-- 11. API-Key 与 OpenAPI 路由授权关系（无 tenant_id，已在 ignore-tables 中）
-- -----------------------------------------------------------------------------
CREATE TABLE apisix_ak_custom_routes
(
    bind_id  BIGINT NOT NULL,
    route_id BIGINT NOT NULL,
    PRIMARY KEY (bind_id, route_id)
);

CREATE INDEX idx_apisix_ak_custom_routes_route ON apisix_ak_custom_routes (route_id);

COMMENT ON TABLE apisix_ak_custom_routes IS 'API-Key 与全局 OpenAPI 路由的授权关系';

-- -----------------------------------------------------------------------------
-- 12. 全局 OpenAPI 路由配置（无 tenant_id，已在 ignore-tables 中）
-- -----------------------------------------------------------------------------
CREATE TABLE apisix_openapi_routes
(
    id              BIGINT       PRIMARY KEY,
    route_key       VARCHAR(64)  NOT NULL,
    route_name      VARCHAR(128) NOT NULL,
    module          VARCHAR(64)  NOT NULL DEFAULT '',
    http_method     VARCHAR(16)  NOT NULL,
    uri             VARCHAR(256) NOT NULL,
    hosts           JSONB,
    upstream_nodes  JSONB        NOT NULL,
    host_header     VARCHAR(256),
    acl_enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    remark          VARCHAR(500) NOT NULL DEFAULT '',
    sync_status     VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    sync_message    VARCHAR(500),
    last_sync_at    TIMESTAMPTZ,
    created_by      VARCHAR(64),
    created_at      TIMESTAMPTZ  DEFAULT now(),
    updated_by      VARCHAR(64),
    updated_at      TIMESTAMPTZ  DEFAULT now(),
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_openapi_route_key CHECK (route_key ~ '^[a-z][a-z0-9_]{1,63}$'),
    CONSTRAINT ck_openapi_http_method CHECK (http_method IN ('GET', 'POST', 'PUT', 'DELETE', 'PATCH')),
    CONSTRAINT ck_openapi_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_openapi_sync_status CHECK (sync_status IN ('PENDING', 'SYNCED', 'FAILED')),
    CONSTRAINT ck_openapi_version CHECK (version >= 0)
);

CREATE UNIQUE INDEX uk_openapi_route_key ON apisix_openapi_routes (route_key);
CREATE INDEX idx_openapi_route_status ON apisix_openapi_routes (status, route_key);

COMMENT ON TABLE apisix_openapi_routes IS '全局 OpenAPI 路由配置；由“同步 API 路由”校准到 APISIX 并启用 ACL';
COMMENT ON COLUMN apisix_openapi_routes.route_key IS '全局唯一路由标识，同步到 APISIX 的 ACL 标签值';
COMMENT ON COLUMN apisix_openapi_routes.upstream_nodes IS '上游节点 JSON 数组：[{host,port,weight}]';
COMMENT ON COLUMN apisix_openapi_routes.acl_enabled IS '是否启用 ACL；关闭时同步为停用以防裸奔';
