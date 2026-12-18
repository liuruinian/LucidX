# LucidX 共享库多租户 SaaS 改造设计

- 日期：2026-12-16
- 状态：已实施并验收
- 范围：共享库多租户 SaaS 的租户管理、产品包管理、RBAC、菜单管理、角色管理、用户管理闭环

## 1. 目标与边界

### 1.1 目标

在现有共享库行级隔离（`ROW`）+ 统一资源树 + 权限池 + 角色授权写时展开的基础上，补齐大厂 SaaS 常见的「套餐模板 → 租户订阅 → 权限池 → 角色授权 → 用户角色 → JWT/动态导航」完整链路：

- 产品包管理：套餐 CRUD、资源树勾选（展示并可勾选 DIR/MENU/BUTTON/API，节点联动级联）、绑定租户数、影响预览。
- 租户产品包配置：单租户绑定一个产品包、菜单预览、换包/清空影响预览、超权角色授权自动清理、会话版本递增。
- 租户管理补齐联系人与套餐字段：联系人、联系电话、绑定域名、账号额度（沿用 `max_users`）、过期时间（沿用 `expire_at`）、产品包。
- 产品包修改自动同步所有已绑定租户的 `PACKAGE` 权限池，保留手工 `MANUAL` 授权，清理超权角色授权。
- 产品包与资源删除保护，避免悬空引用。

### 1.2 不做

- 不改共享库 `ROW` 隔离策略，不做 Schema/DataSource 物理隔离与数据源管理。
- 不引入回收站/逻辑删除，沿用现有物理删除口径。
- 不做批量授权配置、套餐版本化升级/回滚。
- 不照搬截图中的 BladeX 深色样式，沿用 LucidX 当前 Framed Sheet Workspace 视觉体系。

## 2. 数据模型（追加 `V2__product_package.sql`）

> `V1__baseline.sql` 已部署开发库，禁止修改；本次追加 `V2__product_package.sql`。

### 2.1 租户表扩展

`lx_sys_tenant` 新增：

| 字段               | 类型             | 约束                    | 说明                 |
|------------------|----------------|-----------------------|--------------------|
| `package_id`     | `BIGINT`       | 可空                    | 单租户绑定的产品包；平台租户固定为空 |
| `contact_person` | `VARCHAR(64)`  | `NOT NULL DEFAULT ''` | 联系人                |
| `contact_phone`  | `VARCHAR(32)`  | `NOT NULL DEFAULT ''` | 联系电话               |
| `bound_domain`   | `VARCHAR(128)` | `NOT NULL DEFAULT ''` | 绑定域名               |

- 新增索引 `idx_lx_tenant_package (package_id)`。
- 账号额度沿用 `max_users`（NULL 表示不限制）；过期时间沿用 `expire_at`（NULL 表示不限制）。
- 共享库模式下隔离模式默认 `ROW`；`schema_name` / `ds_key` 字段保留兼容，但页面不再暴露数据源/Schema 输入。

### 2.2 产品包表

`lx_sys_product_package`（全局表，无 `tenant_id`）：

| 字段                                                        | 类型             | 约束                    | 说明                                   |
|-----------------------------------------------------------|----------------|-----------------------|--------------------------------------|
| `id`                                                      | `BIGINT`       | PK                    | 应用侧雪花 ID                             |
| `package_code`                                            | `VARCHAR(64)`  | 唯一，非空                 | 创建后不可修改；规则 `^[a-z][a-z0-9_-]{1,63}$` |
| `package_name`                                            | `VARCHAR(128)` | 唯一，非空                 | 产品包名称                                |
| `remark`                                                  | `VARCHAR(500)` | `NOT NULL DEFAULT ''` | 备注                                   |
| `created_by` / `created_at` / `updated_by` / `updated_at` | 沿用审计口径         |                       | 审计字段                                 |

`lx_sys_product_package_resource`（全局关系表）：

| 字段            | 类型       | 约束    | 说明                                 |
|---------------|----------|-------|------------------------------------|
| `package_id`  | `BIGINT` | PK 组成 | 产品包 ID                             |
| `resource_id` | `BIGINT` | PK 组成 | 管理员勾选后的显式资源快照（DIR/MENU/BUTTON/API） |

- 索引 `idx_lx_package_resource_res (resource_id)`。
- 存管理员显式勾选后的资源快照：按钮与接口可单独勾选，资源树后续新增节点不会静默扩权；资源删除时也可直接做引用保护。
- 两张表加入 `lucidx.tenant.ignore-tables` 与 `SystemBootstrapConfigTest`。

## 3. 核心规则

### 3.1 产品包资源选择与校验

- 前端资源树展示全部企业可用资源（`scope=T` 的 `DIR/MENU/BUTTON/API`）；平台专属资源（`scope=P`）及其子树不进入企业套餐候选。
- 勾选支持两种模式：节点联动开启时，勾选/取消目录或菜单会级联子孙，取消单个按钮/接口时会联动取消未全选的父菜单/目录、保留其他已选子节点；关闭联动时只切换当前节点。
- 后端接收勾选后的资源 ID 列表，校验非空、节点存在、全部为 `scope=T`、数量不超过 2000；保存的是显式资源快照，不再强制展开 DIR/MENU 的后代，从而支持按钮/接口单独勾选与取消。
- 显式选择平台专属资源直接拒绝。

### 3.2 权限池来源：PACKAGE / MANUAL

- `lx_sys_tenant_resource` 原有 `grant_source` 正式启用：
    - `PACKAGE`：租户绑定产品包展开后的闭包，由套餐绑定/同步写入。
    - `MANUAL`：手工补充授权，由现有权限池手工 API 写入。
- 有效权限池 = `PACKAGE ∪ MANUAL`。
- 手工权限池 API `PUT /system/tenant/{id}/resources` 调整为：只替换该租户 `MANUAL` 行，保留 `PACKAGE` 行；清理超权角色授权并递增会话版本。
- 套餐绑定/换包/产品包修改只替换 `PACKAGE` 行，保留 `MANUAL` 行；两者重叠时保留先存在行（`ON CONFLICT DO NOTHING`），手工授权不因产品包回收而丢失。

### 3.3 租户绑定产品包

- 单租户绑定一个产品包：`package_id` 可空；`packageId = null` 表示清空套餐。
- 平台租户不允许绑定产品包。
- `PUT /system/tenant/{id}/package`：
    1. 校验租户存在、非平台租户、目标产品包存在（非空时）；
    2. 删除该租户全部 `PACKAGE` 行，写入目标产品包闭包为 `PACKAGE` 行；
    3. 计算有效权限池（`MANUAL ∪ PACKAGE`）；
    4. 清理该租户所有已不在有效权限池内的 `lx_sys_role_resource` 行；
    5. 更新 `lx_sys_tenant.package_id`；
    6. 仅当权限池或角色授权实际发生变化时递增 `session_version`，幂等重复提交不踢下线。

### 3.4 产品包修改自动同步

- 先计算旧闭包与新闭包，提供只读影响预览：
    - 新增/回收资源数；
    - 受影响租户数；
    - 待清理角色授权行数与角色数。
- 保存时事务内完成：
    1. 更新 `lx_sys_product_package` 与 `lx_sys_product_package_resource`；
    2. 查询所有 `package_id = 当前套餐` 的租户，逐个同步 `PACKAGE` 池行（保留 `MANUAL`）；
    3. 清理每个受影响租户超出新有效权限池的角色授权行；
    4. 仅对实际发生变化的租户递增 `session_version`。
- 跨租户查询/清理使用显式 `tenant_id` 条件并标注 `@TenantIgnore`，不依赖上下文切换；测试必须覆盖跨租户隔离。

### 3.5 删除保护

- 产品包被任意租户绑定时禁止删除，返回绑定数量；无绑定时删除套餐及套餐资源行。
- 资源删除新增校验：被产品包引用时禁止删除（仍保留子节点/角色引用校验）。
- 删除租户时同步清理该租户权限池关系。

### 3.6 运行时鉴权

- 现有运行时链路不变：JWT 权限来自用户启用角色授权 ∩ 有效权限池（平台租户跳过池子）∩ active；导航继续按 `scope=T` + 权限池过滤；隐藏/停用逻辑不变。
- 产品包管理、租户产品包配置相关菜单/按钮/API 资源全部为 `scope=P`（平台专属），不会进入企业套餐。

## 4. 后端设计（COLA 四层）

### 4.1 领域层

- 新增 `ProductPackage` 聚合：编码/名称/备注校验、编码不可变、`create / restore / update`。
- 新增 `ProductPackageGateway`：分页/详情/编码名称唯一/新增/更新/删除/套餐资源集合/绑定租户计数/同步查询绑定租户。
- 扩展 `Tenant` 聚合与 `TenantGateway`：联系人、联系电话、绑定域名、`packageId`；`bindPackage` 不变量；联系方式更新方法。
- 扩展 `TenantResourceGateway`：按来源读取/替换 `PACKAGE` / `MANUAL`、读取有效池。
- 扩展 `RoleGateway`（或新增清理端口）：按租户清理超出有效权限池的角色授权，返回删除行数与涉及角色数。
- 扩展 `ResourceGateway`：统计产品包引用。
- 抽取领域能力：套餐闭包展开与校验、套餐影响计算、权限池同步与角色超权清理。

### 4.2 应用层与接口

- 产品包接口（权限 `system:package:*`）：
    - `GET /system/package/page`（`system:package:list`）
    - `GET /system/package/{id}`（`system:package:list`）
    - `POST /system/package`（`system:package:create`）
    - `PUT /system/package`（`system:package:update`）
    - `DELETE /system/package/{id}`（`system:package:delete`）
    - `POST /system/package/impact-preview`（`system:package:update`，只读）
    - `GET /system/package/options`（`system:tenant:assign-package`）
- 租户套餐接口：
    - `GET /system/tenant/{id}/package`（`system:tenant:list`）
    - `POST /system/tenant/{id}/package/preview`（`system:tenant:assign-package`，只读）
    - `PUT /system/tenant/{id}/package`（`system:tenant:assign-package`）
- 租户接口扩展：创建/更新 DTO、VO 增加联系人/联系电话/绑定域名/`packageId`/`packageName`；关键字过滤同时匹配租户编码、名称、联系人。
- 幂等：套餐更新内容未变化、租户绑定同一套餐且池/角色无变化时不递增 `session_version`。

### 4.3 种子与配置

- `R__resource_seed.sql` 追加平台专属资源：
    - 菜单 `1700`：产品包管理（`system:package:list`、`/system/package`、`system/package/index`）
    - 按钮 `1701~1703`：新建/编辑/删除产品包
    - 按钮 `1104`：配置产品包（`system:tenant:assign-package`）
    - API：产品包分页/详情/创建/编辑/删除/影响预览/下拉选项，租户套餐查询/预览/绑定
    - 平台管理员授权块改为幂等授予全部资源，确保新增资源自动补齐
- 资源树总数更新为 1 DIR + 7 MENU + 27 BUTTON + 70 API（企业可用 scope=T 共 78 项，平台专属 27 项）。

## 5. 前端设计

### 5.1 租户管理页

- 顶部操作：新建租户、产品包管理（跳转 `/system/package`，`v-perm="'system:package:list'"`）。
- 筛选：关键字（租户编码/名称/联系人）+ 状态。
- 列表列：租户编码、租户名称、类型、联系人、联系电话、账号额度、过期时间、绑定域名、产品包、状态、操作。
- 行操作：编辑、产品包配置（`system:tenant:assign-package`）、启停、删除；平台租户不显示产品包配置。
- 新建/编辑表单：租户编码（编辑只读）、租户名称、租户类型、联系人、联系电话、绑定域名、账号额度（不限制可清空）、过期时间（日期控件可清空）、隔离模式（共享库默认 ROW，不暴露 Schema/数据源输入）；带必填/格式校验与服务端错误展示。

### 5.2 租户产品包配置弹窗

- 产品包单选下拉（可清空）；显示产品包资源预览树（只读，展示 DIR/MENU/BUTTON/API 层级与类型标签及资源统计）。预览树默认展开目录、折叠菜单，支持逐级展开/收起与“展开全部 / 收起全部”，节点显示子资源总数，区域限高滚动。
- 选择/清空时调用预览接口展示影响摘要：新增/回收资源数、有效池资源数、待清理超权角色授权、是否使会话失效。
- 提交调用绑定接口；成功后提示并刷新租户列表；平台或权限不足时不展示入口。

### 5.3 产品包管理页 `/system/package`

- 列表：产品包名称、编码、备注、资源统计（菜单/按钮/接口）、绑定租户数、更新时间、操作（编辑/删除）。
- 筛选：关键字（名称/编码）。
- 新建/编辑弹窗：
    - 产品包编码（创建可填，编辑只读）、产品包名称、备注；
    - 资源树展示 `scope=T` 的 DIR/MENU/BUTTON/API，同级按目录/菜单/按钮/接口分组，按钮与接口带类型标签并可单独勾选；支持节点联动开关、全选/反选、已选摘要；
    - 展开体验：默认只展开目录、折叠菜单（避免一打开就是几十行按钮/接口）；节点显示“总数/已选数”统计；提供“展开全部 / 收起全部”与逐级展开/收起；编辑已有套餐时自动展开包含已选资源的祖先路径；底部按目录/菜单/按钮/接口分类汇总已选数量；
    - 编辑保存前若绑定租户 > 0 或影响预览有变化，展示确认（新增/回收资源、受影响租户、清理超权授权数）；
    - 已选快照即套餐资源，按钮/接口可粒度化控制。
- 删除：绑定租户 > 0 时禁用并提示原因，否则确认后删除。
- 新增 `api/package.ts`、类型定义、`packageTree.ts` 等 helper；更新 `demoNavigation.ts` 与动态路由。

## 6. 测试与验收

### 6.1 后端

- 领域/单测：套餐编码与名称校验、资源选择校验与平台专属拒绝、影响计算。
- 集成测试：
    - 创建/更新/删除套餐与闭包落库；
    - 绑定套餐写入 `PACKAGE` 池、保留 `MANUAL`、超权角色清理、会话版本递增与幂等；
    - 产品包修改自动同步已绑定租户，不影响未绑定租户；
    - 清空套餐仅回收 `PACKAGE`，保留 `MANUAL`；
    - 手工池 API 只替换 `MANUAL`；
    - 平台租户绑定拒绝、绑定租户存在时删除拒绝、资源被套餐引用时删除拒绝；
    - 租户字段读写与关键字过滤。
- 迁移/种子：`V2` 迁移测试；更新 `BaselineMigrationTest` 表集合、`ResourceSeedTest` 资源数量/语义/平台管理员全量授权、`SystemBootstrapConfigTest` 忽略表。
- 全量 `lucidx-system` 测试 + ArchUnit 通过。

### 6.2 前端与 E2E

- 单测：`packageTree`、产品包页/弹窗、租户页/产品包弹窗关键交互与校验。
- `npm run lint`、`type-check`、`format:check`、`test:unit`、`build` 通过。
- Playwright 新增 `e2e/package.spec.ts`：
    - 平台管理员新建产品包（选用户管理等 T 资源）→ 绑定到新建测试租户 → 预览菜单与影响 → 修改产品包验证同步/超权提示 → 解绑/清理删除保护。
- 重启 `lucidx-system` 自动应用 V2 并重跑资源种子；平台管理员导航可见产品包管理，租户页可配置产品包。

## 7. 实施与验收结果

| 项                                                   | 结果                                                                                                                                                        |
|-----------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------|
| 后端全量测试（Testcontainers）                              | 全部通过（含 `ProductPackageTest` 2、`ProductPackageServiceIntegrationTest` 6、`BaselineMigrationTest` 7、`ResourceSeedTest` 7、`TenantServiceIntegrationTest` 9 等） |
| 前端 `test:unit`                                      | 31 个测试文件 / 93 个用例通过                                                                                                                                       |
| 前端 `lint` / `type-check` / `format:check` / `build` | 全部通过（829 modules）                                                                                                                                         |
| Playwright 全量 E2E                                   | 6 passed（API-Key、登录导航、字典、菜单、产品包闭环、租户角色用户）                                                                                                                 |
| 开发库 Flyway                                          | 已应用 `V2 - product package`，重跑 `resource seed`；平台管理员幂等补齐新产品包资源授权                                                                                           |
| 开发库服务                                               | 8082 健康检查 200，`Successfully validated 6 migrations`，`Schema "public" is up to date`                                                                       |
