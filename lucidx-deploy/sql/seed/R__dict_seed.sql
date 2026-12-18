-- =============================================================================
-- 字典种子（可重复执行）
--
-- 只初始化系统运行所需的基础枚举；ON CONFLICT DO NOTHING 保证重复执行无副作用。
-- 主键写死，便于幂等与后续引用。
-- =============================================================================

INSERT INTO lx_sys_dict_type
  (id, type_code, type_name, description, system_flag, status)
VALUES (30001, 'tenant_status', '租户状态', '租户启用与停用状态', TRUE, 'ACTIVE'),
       (30002, 'data_scope', '数据范围', '角色数据权限范围', TRUE, 'ACTIVE')
ON CONFLICT DO NOTHING;

INSERT INTO lx_sys_dict_item
  (id, type_code, label, value, sort_no, status, remark)
VALUES (31001, 'tenant_status', '启用', 'ACTIVE', 1, 'ACTIVE', '租户可正常登录与访问'),
       (31002, 'tenant_status', '停用', 'DISABLED', 2, 'ACTIVE', '租户暂停登录与访问'),
       (31003, 'data_scope', '本人', 'SELF', 1, 'ACTIVE', '仅本人数据'),
       (31004, 'data_scope', '全部', 'ALL', 2, 'ACTIVE', '全部数据')
ON CONFLICT DO NOTHING;
