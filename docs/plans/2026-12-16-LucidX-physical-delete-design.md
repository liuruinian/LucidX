# LucidX 物理删除改造设计

- 日期：2026-12-16
- 状态：已实施并验收
- 范围：数据库迁移、ORM Starter、COLA 持久化、认证 SQL、测试与文档

## 1. 目标

将 LucidX 中所有基于 `del_flag` 的逻辑删除改为物理删除，并从最终数据库 schema、Java 代码与测试中移除 `del_flag`。

## 2. 已确认决策

| 议题     | 决策                                              |
|--------|-------------------------------------------------|
| 迁移方式   | 保留 V1/V3/V4 历史脚本不变，新增 `V5__physical_delete.sql` |
| 存量软删数据 | V5 中物理清理 `del_flag='1'` 的记录及关联关系行               |
| 删除语义   | 删除即物理删除，编码/用户名/客户编码/路由标识可立即复用                   |
| AppKey | 保持现状全局唯一索引；物理删除后无墓碑记录，生成器随机值实际不复用               |
| 租户删除边界 | 保持原语义：只删租户记录，不级联删除用户/角色                         |

## 3. V5 迁移

### 3.1 清理关系表与软删数据

按先关系后主体的顺序：

1. 清理 `lx_sys_user_role` 中已软删用户或角色对应的关系行。
2. 清理 `lx_sys_role_resource` 中已软删角色或资源对应的关系行。
3. 清理 `lx_sys_tenant_resource` 中已软删租户或资源对应的关系行。
4. 清理 `apisix_ak_custom_routes` 中已软删密钥或路由对应的关系行。
5. 物理删除以下 8 张表中 `del_flag='1'` 的记录：
    - `lx_sys_tenant`
    - `lx_sys_user`
    - `lx_sys_resource`
    - `lx_sys_role`
    - `lx_sys_dict_type`
    - `lx_sys_dict_item`
    - `apisix_ak_custom_binds`
    - `apisix_openapi_routes`

### 3.2 索引与约束

- 删除并重建以下部分唯一索引为普通唯一索引：
    - `uk_lx_tenant_code`（`tenant_code`）
    - `uk_lx_user`（`tenant_id, username`）
    - `uk_lx_resource_code`（`resource_code`）
    - `uk_lx_role`（`tenant_id, role_code`）
    - `uk_lx_dict_type_code`（`type_code`）
    - `uk_lx_dict_item_type_value`（`type_code, value`）
    - `uk_apisix_customer_tenant`（`tenant_id, customer_code`）
    - `uk_openapi_route_key`（`route_key`）
- 删除并重建 API-Key 的 3 个部分普通索引为普通索引：
    - `idx_apisix_binding`、`idx_apisix_tenant`、`idx_apisix_user`
- 删除依赖 `del_flag` 的检查约束：
    - `ck_apisix_deleted`
    - `ck_apisix_deleted_binding`
    - `ck_openapi_deleted`

### 3.3 删除列

对上述 8 张表执行 `DROP COLUMN IF EXISTS del_flag`。

### 3.4 种子兼容

`R__resource_seed.sql` 中平台管理员授权 SQL 移除 `r.del_flag='0'` 与 `t.del_flag='0'` 条件，确保 V5 后重复执行不报错。

## 4. Java 改造

### 4.1 ORM 与 DO

- 8 个 DO 移除 `@TableLogic` 与 `delFlag` 字段：
    - `TenantDO`、`UserDO`、`ResourceDO`、`RoleDO`
    - `DictTypeDO`、`DictItemDO`
    - `ApiKeyBindDO`、`OpenApiRouteDO`
- `LxMetaObjectHandler` 移除 `delFlag` 填充与相关常量。
- `LxConstants` 移除 `DEL_FLAG_NO/YES`。
- starter 测试实体与断言同步移除 `delFlag`。

### 4.2 手写 SQL

- `UserMapper`：认证查询与按租户查询移除全部 `del_flag='0'`。
- `ResourceMapper.selectResourceRows`：移除 `where del_flag='0'`。
- `ApiKeyBindMapper`：查询列与 WHERE 移除 `del_flag`，分页条件改用动态 `<where>`。

### 4.3 物理删除实现

| 聚合         | 删除动作                                                       |
|------------|------------------------------------------------------------|
| 租户         | 直接物理删除租户行                                                  |
| 用户         | 物理删除用户，并清理 `lx_sys_user_role`                              |
| 角色         | 物理删除角色，并清理 `lx_sys_role_resource`、`lx_sys_user_role`       |
| 资源         | 物理删除资源，并清理 `lx_sys_role_resource`、`lx_sys_tenant_resource` |
| 字典类型/字典项   | 直接物理删除                                                     |
| API-Key    | APISIX 清理后，按 `id + version` 物理删除并清理授权关系                    |
| OpenAPI 路由 | 物理删除路由并清理 `apisix_ak_custom_routes` 引用                     |

## 5. 测试

- 更新迁移测试：物理删除后编码可复用，唯一索引为普通唯一索引。
- 新增 V5 迁移测试：模拟 V4 软删数据与关系行，升级 V5 后数据被清理、所有表无 `del_flag` 列。
- 更新集成测试：删除后 `select count(*) = 0`，不再查询 `del_flag`。
- 更新 ORM Starter 测试：移除 `delFlag`；验证 `deleteById` 为物理删除。
- 执行全量 `mvn verify -Dlucidx.testcontainers=true`、前端单测/E2E 回归与云端实际迁移验证。
