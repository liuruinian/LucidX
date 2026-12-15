-- =============================================================================
-- V4：API-Key 绑定、授权关系与全局 OpenAPI 路由
--
-- apisix_ak_custom_binds 带 tenant_id，纳入租户拦截器；
-- apisix_ak_custom_routes 为关系表、apisix_openapi_routes 为全局表，二者不带 tenant_id，
-- 必须同步加入 lucidx.tenant.ignore-tables。
-- 主键由应用侧雪花算法生成。
-- =============================================================================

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
    del_flag        CHAR(1)      NOT NULL DEFAULT '0',
    version         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_apisix_app_key CHECK (app_key ~ '^[A-Za-z0-9._:@-]{1,128}$'),
    CONSTRAINT ck_apisix_bind_status CHECK (bind_status IN (0, 1)),
    CONSTRAINT ck_apisix_binding CHECK ((bind_status = 0 AND user_id IS NULL) OR (bind_status = 1 AND user_id IS NOT NULL)),
    CONSTRAINT ck_apisix_deleted CHECK (del_flag IN ('0', '1')),
    CONSTRAINT ck_apisix_deleted_binding CHECK (del_flag = '0' OR (bind_status = 0 AND status = 0)),
    CONSTRAINT ck_apisix_ext CHECK (ext_json IS NULL OR (jsonb_typeof(ext_json) = 'object' AND octet_length(ext_json::text) <= 8192)),
    CONSTRAINT ck_apisix_secret CHECK (secret_key LIKE 'AK:%'),
    CONSTRAINT ck_apisix_status CHECK (status IN (0, 1)),
    CONSTRAINT ck_apisix_sync_status CHECK (sync_status IN ('PENDING', 'SYNCED', 'FAILED')),
    CONSTRAINT ck_apisix_version CHECK (version >= 0)
);

CREATE UNIQUE INDEX uk_apisix_app_key ON apisix_ak_custom_binds (app_key);
CREATE UNIQUE INDEX uk_apisix_customer_tenant ON apisix_ak_custom_binds (tenant_id, customer_code) WHERE del_flag = '0';
CREATE INDEX idx_apisix_binding ON apisix_ak_custom_binds (tenant_id, bind_status, status) WHERE del_flag = '0';
CREATE INDEX idx_apisix_tenant ON apisix_ak_custom_binds (tenant_id) WHERE del_flag = '0';
CREATE INDEX idx_apisix_user ON apisix_ak_custom_binds (user_id) WHERE del_flag = '0';

COMMENT ON TABLE apisix_ak_custom_binds IS 'APISIX HMAC 客户身份绑定；APISIX 侧 Consumer/HMAC 凭证由本系统同步维护；本表不参与验签';
COMMENT ON COLUMN apisix_ak_custom_binds.id IS '主键ID';
COMMENT ON COLUMN apisix_ak_custom_binds.tenant_id IS '认证上下文确定的归属租户，创建后不可修改';
COMMENT ON COLUMN apisix_ak_custom_binds.customer_code IS '客户编码，同租户未删除记录唯一';
COMMENT ON COLUMN apisix_ak_custom_binds.app_key IS 'APISIX HMAC credential username/keyId；全局唯一，删除后不复用';
COMMENT ON COLUMN apisix_ak_custom_binds.secret_key IS 'AES-GCM 密文副本，禁止查询输出或写入授权缓存';
COMMENT ON COLUMN apisix_ak_custom_binds.user_id IS '绑定的同租户用户 ID，NULL 表示未绑定';
COMMENT ON COLUMN apisix_ak_custom_binds.bind_status IS '0 未绑定，1 已绑定同租户正常用户';
COMMENT ON COLUMN apisix_ak_custom_binds.status IS '1 启用，0 禁用；默认启用但未绑定不能访问';
COMMENT ON COLUMN apisix_ak_custom_binds.ext_json IS '最多 8192 字节的 JSON 对象，不参与授权';
COMMENT ON COLUMN apisix_ak_custom_binds.del_flag IS '删除标识，0 正常，1 删除';
COMMENT ON COLUMN apisix_ak_custom_binds.version IS '乐观锁版本，所有修改使用条件更新';

CREATE TABLE apisix_ak_custom_routes
(
    bind_id  BIGINT NOT NULL,
    route_id BIGINT NOT NULL,
    PRIMARY KEY (bind_id, route_id)
);

CREATE INDEX idx_apisix_ak_custom_routes_route ON apisix_ak_custom_routes (route_id);

COMMENT ON TABLE apisix_ak_custom_routes IS 'API-Key 与全局 OpenAPI 路由的授权关系';

CREATE TABLE apisix_openapi_routes
(
    id                BIGINT       PRIMARY KEY,
    route_key         VARCHAR(64)  NOT NULL,
    route_name        VARCHAR(128) NOT NULL,
    module            VARCHAR(64)  NOT NULL DEFAULT '',
    http_method       VARCHAR(16)  NOT NULL,
    uri               VARCHAR(256) NOT NULL,
    hosts             JSONB,
    upstream_nodes    JSONB        NOT NULL,
    host_header       VARCHAR(256),
    acl_enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    remark            VARCHAR(500) NOT NULL DEFAULT '',
    sync_status       VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    sync_message      VARCHAR(500),
    last_sync_at      TIMESTAMPTZ,
    created_by        VARCHAR(64),
    created_at        TIMESTAMPTZ  DEFAULT now(),
    updated_by        VARCHAR(64),
    updated_at        TIMESTAMPTZ  DEFAULT now(),
    del_flag          CHAR(1)      NOT NULL DEFAULT '0',
    version           BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_openapi_route_key CHECK (route_key ~ '^[a-z][a-z0-9_]{1,63}$'),
    CONSTRAINT ck_openapi_http_method CHECK (http_method IN ('GET', 'POST', 'PUT', 'DELETE', 'PATCH')),
    CONSTRAINT ck_openapi_status CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT ck_openapi_sync_status CHECK (sync_status IN ('PENDING', 'SYNCED', 'FAILED')),
    CONSTRAINT ck_openapi_deleted CHECK (del_flag IN ('0', '1')),
    CONSTRAINT ck_openapi_version CHECK (version >= 0)
);

CREATE UNIQUE INDEX uk_openapi_route_key ON apisix_openapi_routes (route_key) WHERE del_flag = '0';
CREATE INDEX idx_openapi_route_status ON apisix_openapi_routes (status, route_key);

COMMENT ON TABLE apisix_openapi_routes IS '全局 OpenAPI 路由配置；由“同步 API 路由”校准到 APISIX 并启用 ACL';
COMMENT ON COLUMN apisix_openapi_routes.route_key IS '全局唯一路由标识，同步到 APISIX 的 ACL 标签值';
COMMENT ON COLUMN apisix_openapi_routes.upstream_nodes IS '上游节点 JSON 数组：[{host,port,weight}]';
COMMENT ON COLUMN apisix_openapi_routes.acl_enabled IS '是否启用 ACL；关闭时同步为停用以防裸奔';
