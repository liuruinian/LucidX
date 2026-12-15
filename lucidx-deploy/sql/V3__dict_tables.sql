-- =============================================================================
-- V3：字典类型与字典项
--
-- 两张表都是全局共享表，不带 tenant_id；必须同步加入 lucidx.tenant.ignore-tables。
-- 主键由应用侧雪花算法生成；唯一约束使用部分唯一索引，软删后可复用编码与值。
-- =============================================================================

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
    updated_at  TIMESTAMPTZ           DEFAULT now(),
    del_flag    CHAR(1)      NOT NULL DEFAULT '0'
);

CREATE UNIQUE INDEX uk_lx_dict_type_code ON lx_sys_dict_type (type_code) WHERE del_flag = '0';
CREATE INDEX idx_lx_dict_type_status ON lx_sys_dict_type (status, type_code);

COMMENT ON TABLE lx_sys_dict_type IS '全局字典类型；所有租户共享，由平台统一维护';
COMMENT ON COLUMN lx_sys_dict_type.type_code IS '类型编码：小写字母开头，仅含小写字母/数字/下划线';
COMMENT ON COLUMN lx_sys_dict_type.system_flag IS '系统内置类型：不可删除、不可改编码';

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
    updated_at TIMESTAMPTZ           DEFAULT now(),
    del_flag   CHAR(1)      NOT NULL DEFAULT '0'
);

CREATE UNIQUE INDEX uk_lx_dict_item_type_value ON lx_sys_dict_item (type_code, value) WHERE del_flag = '0';
CREATE INDEX idx_lx_dict_item_type ON lx_sys_dict_item (type_code, sort_no);
CREATE INDEX idx_lx_dict_item_status ON lx_sys_dict_item (status);

COMMENT ON TABLE lx_sys_dict_item IS '全局字典项；同一类型下 value 唯一';
COMMENT ON COLUMN lx_sys_dict_item.type_code IS '所属字典类型编码';
COMMENT ON COLUMN lx_sys_dict_item.value IS '字典实际值；系统内置字典项不可修改';
