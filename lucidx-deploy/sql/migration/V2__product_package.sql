-- =============================================================================
-- V2：共享库多租户 SaaS 产品包与租户扩展字段
--
-- 产品包是全局套餐模板（无 tenant_id，需加入 lucidx.tenant.ignore-tables），
-- lx_sys_product_package_resource 保存写时展开后的完整资源闭包（DIR/MENU/BUTTON/API）。
-- 租户单包绑定 + 权限池按 grant_source 区分 PACKAGE / MANUAL。
-- =============================================================================

ALTER TABLE lx_sys_tenant
    ADD COLUMN package_id BIGINT,
    ADD COLUMN contact_person VARCHAR(64) NOT NULL DEFAULT '',
    ADD COLUMN contact_phone VARCHAR(32) NOT NULL DEFAULT '',
    ADD COLUMN bound_domain VARCHAR(128) NOT NULL DEFAULT '';

CREATE INDEX idx_lx_tenant_package ON lx_sys_tenant (package_id);

COMMENT ON COLUMN lx_sys_tenant.package_id IS '绑定的产品包主键；NULL 表示未绑定，平台租户固定为 NULL';
COMMENT ON COLUMN lx_sys_tenant.contact_person IS '租户联系人';
COMMENT ON COLUMN lx_sys_tenant.contact_phone IS '租户联系电话';
COMMENT ON COLUMN lx_sys_tenant.bound_domain IS '租户绑定域名';

CREATE TABLE lx_sys_product_package
(
    id           BIGINT       PRIMARY KEY,
    package_code VARCHAR(64)  NOT NULL,
    package_name VARCHAR(128) NOT NULL,
    remark       VARCHAR(500) NOT NULL DEFAULT '',
    created_by   VARCHAR(64),
    created_at   TIMESTAMPTZ           DEFAULT now(),
    updated_by   VARCHAR(64),
    updated_at   TIMESTAMPTZ           DEFAULT now()
);

CREATE UNIQUE INDEX uk_lx_package_code ON lx_sys_product_package (package_code);
CREATE UNIQUE INDEX uk_lx_package_name ON lx_sys_product_package (package_name);

COMMENT ON TABLE lx_sys_product_package IS '产品包（全局套餐模板）：按菜单目录展开资源闭包，供租户单包绑定';
COMMENT ON COLUMN lx_sys_product_package.package_code IS '套餐编码：小写字母开头，仅含小写字母/数字/下划线/中划线，长度 2~64，创建后不可修改';
COMMENT ON COLUMN lx_sys_product_package.package_name IS '套餐名称，全局唯一';
COMMENT ON COLUMN lx_sys_product_package.remark IS '套餐备注';

CREATE TABLE lx_sys_product_package_resource
(
    package_id  BIGINT NOT NULL,
    resource_id BIGINT NOT NULL,
    PRIMARY KEY (package_id, resource_id)
);

CREATE INDEX idx_lx_package_resource_res ON lx_sys_product_package_resource (resource_id);

COMMENT ON TABLE lx_sys_product_package_resource IS '产品包资源闭包：保存时展开 DIR/MENU 的全部子孙（DIR/MENU/BUTTON/API）';
