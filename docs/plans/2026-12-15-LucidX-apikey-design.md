# LucidX API-Key 模块设计

- 日期：2026-12-15
- 状态：已实施并通过真实 APISIX 3.21 验收
- 范围：完整后端 + 前端 + APISIX 同步与路由校准
- 架构：APISIX 原生 `hmac-auth + acl`，LucidX 负责生命周期与授权

## 1. 目标

在 LucidX 中提供独立的 API Key 管理能力：

- 维护客户与 API Key 绑定关系、生命周期与凭证同步。
- AppKey 与 APISIX Consumer/HMAC Credential 自动同步。
- 更新副本时同 AppKey 轮换 Secret，旧 Secret 立即失效。
- 绑定同租户正常用户；未绑定、客户禁用、用户/租户无效时不可访问。
- API 授权决定 AppKey 可调用的 OpenAPI 路由，未授权接口由 APISIX 直接 403。
- 维护全局 OpenAPI 路由表，并将路由创建/校准到 APISIX 并启用 ACL。
- 提供凭证查看、签名工具与请求调试体验。

## 2. 已确认决策

| 议题    | 决策                                                  |
|-------|-----------------------------------------------------|
| 表结构   | 保留 `apisix_ak_custom_binds` 表名，字段适配 LucidX 多租户与审计规范 |
| 拦截架构  | APISIX 原生 `hmac-auth + acl` + 消费者标签同步               |
| 更新副本  | 同 AppKey 轮换 Secret，旧 Secret 立即失效                    |
| 路由配置源 | 全局 OpenAPI 路由表 + API-Key 页内“API 路由”页签               |
| 上游    | 每路由独立 `upstream_nodes`，可选 `host_header`             |
| 路由同步  | 增量校准 + 停用 status=0 + 可选清理表外 managed 路由              |
| 调试能力  | 全部包含：凭证、轮换、授权、绑定、启停、删除、签名工具、请求调试                    |
| 同步兜底  | 变更即同步 + 用户/租户事件同步 + 定时对账                            |
| 密钥存储  | AES-GCM 密文 `AK:v1:`，查询接口永不返回 Secret                 |

## 3. 数据模型

### 3.1 `apisix_ak_custom_binds`

保留表名，适配 LucidX：

| 字段               | 类型           | 说明                                                  |
|------------------|--------------|-----------------------------------------------------|
| `id`             | BIGINT       | 应用侧雪花主键                                             |
| `tenant_id`      | BIGINT       | 归属租户；创建后不可修改，纳入租户拦截器                                |
| `customer_code`  | VARCHAR(64)  | 客户编码；同租户未删除唯一                                       |
| `customer_name`  | VARCHAR(128) | 客户名称                                                |
| `customer_type`  | VARCHAR(32)  | 客户类型                                                |
| `contact_person` | VARCHAR(64)  | 联系人                                                 |
| `contact_phone`  | VARCHAR(32)  | 联系电话                                                |
| `contact_email`  | VARCHAR(128) | 联系邮箱                                                |
| `region`         | VARCHAR(64)  | 所属区域                                                |
| `app_key`        | VARCHAR(128) | APISIX HMAC 凭证 keyId 与 Consumer username；全局唯一且删除不复用 |
| `secret_key`     | TEXT         | `AK:v1:` 开头的 AES-GCM 密文                             |
| `user_id`        | BIGINT       | 绑定的同租户用户 ID                                         |
| `bind_status`    | SMALLINT     | 0 未绑定，1 已绑定                                         |
| `bind_time`      | TIMESTAMPTZ  | 最近绑定时间                                              |
| `unbind_time`    | TIMESTAMPTZ  | 最近解绑时间                                              |
| `bind_by`        | VARCHAR(64)  | 绑定/解绑操作人                                            |
| `status`         | SMALLINT     | 1 启用，0 禁用                                           |
| `version`        | BIGINT       | 乐观锁版本                                               |
| `sync_status`    | VARCHAR(16)  | `SYNCED / PENDING / FAILED`                         |
| `sync_message`   | VARCHAR(500) | 最近同步错误摘要                                            |
| `last_sync_at`   | TIMESTAMPTZ  | 最近同步时间                                              |
| `remark`         | VARCHAR(500) | 备注                                                  |
| `ext_json`       | JSONB        | 最多 8192 字节 JSON 对象，不参与授权                            |
| `created_by/at`  | 审计字段         | 创建人/时间                                              |
| `updated_by/at`  | 审计字段         | 更新人/时间                                              |

约束与索引：

- `uk_apisix_app_key`：`app_key` 全局唯一
- `uk_apisix_customer_tenant`：`(tenant_id, customer_code)`
- `ck_apisix_app_key`：`^[A-Za-z0-9._:@-]{1,128}$`
- `ck_apisix_bind_status`、`ck_apisix_binding`、`ck_apisix_status`、`ck_apisix_ext`、`ck_apisix_version`
- 索引：`(tenant_id, bind_status, status)`、`(tenant_id)`、`(user_id)`

### 3.2 `apisix_ak_custom_routes`

- `bind_id BIGINT NOT NULL`
- `route_id BIGINT NOT NULL`
- 主键 `(bind_id, route_id)`
- 无租户列；读写前先校验密钥归属当前租户

### 3.3 `apisix_openapi_routes`

全局表，加入租户忽略清单：

| 字段                                                    | 说明                             |
|-------------------------------------------------------|--------------------------------|
| `id`                                                  | 雪花主键                           |
| `route_key`                                           | 全局唯一路由标识                       |
| `route_name`                                          | 路由名称                           |
| `module`                                              | 所属模块/分组                        |
| `http_method`                                         | GET/POST/PUT/DELETE/PATCH      |
| `uri`                                                 | APISIX 路由 URI                  |
| `hosts`                                               | 可选 hosts JSON 数组               |
| `upstream_nodes`                                      | JSON 数组 `{host, port, weight}` |
| `host_header`                                         | 可选上游 Host                      |
| `acl_enabled`                                         | 是否启用 ACL                       |
| `status`                                              | ACTIVE / DISABLED              |
| `remark`                                              | 备注                             |
| `last_sync_status`、`last_sync_message`、`last_sync_at` | 同步状态                           |
| 审计列                                                   | 同 LucidX 规范（物理删除，无逻辑删除列）       |

## 4. APISIX 同步与 ACL

### 4.1 消费者与凭证

- Consumer `username = AppKey`
- Credential ID：`lucidx-hmac-{AppKey}`
- Credential `key_id = AppKey`，`secret_key = 明文 Secret`
- Admin API：
    - `PUT /apisix/admin/consumers`
    - `PUT /apisix/admin/consumers/{appKey}/credentials/lucidx-hmac-{appKey}`
    - `DELETE /apisix/admin/consumers/{appKey}/credentials/lucidx-hmac-{appKey}`
    - `DELETE /apisix/admin/consumers/{appKey}`

Consumer 标签：

- `lucidx-managed = "true"`
- `lucidx-tenant-id`
- `lucidx-bind-id`
- `lucidx-customer-code`
- `ak_routes = "routeA,routeB"` 或 `"__none__"`

### 4.2 路由

- Route ID：`lucidx_{route_key}`
- 插件：
    - `hmac-auth: {}`
    - `acl.allow_labels.ak_routes = [route_key]`
    - `acl.rejected_code = 403`
    - `acl.rejected_msg = "API Key is not authorized for this route"`
    - `prometheus: {}`
- 标签：`lucidx-managed="true"`、`lucidx-route-key={route_key}`
- 上游：使用 `upstream_nodes` 生成 roundrobin nodes；可选 `pass_host=rewrite` + `upstream_host=host_header`

### 4.3 有效访问判定

仅当以下条件全部满足时，消费者 `ak_routes` 写入已授权路由码：

- 密钥 `status=1`
- `bind_status=1` 且 `user_id` 非空
- 用户属于同租户且状态 ACTIVE
- 租户状态 ACTIVE 且未过期
- 路由记录 ACTIVE、`acl_enabled=true` 且与授权关系匹配

任一条件不满足时写入 `__none__`，APISIX ACL 直接返回 403。

### 4.4 生命周期同步

| 操作        | 本地动作                          | APISIX 动作                       |
|-----------|-------------------------------|---------------------------------|
| 新建        | 生成 AppKey/Secret、加密入库         | 创建 Consumer + Credential + 有效标签 |
| 编辑        | 更新客户资料                        | 必要时刷新标签                         |
| 更新副本      | 同 AppKey 生成新 Secret 并覆盖密文     | 覆盖 Credential，旧 Secret 立即失效     |
| 删除        | 物理删除绑定记录并清理授权关系               | 删除 Credential + Consumer        |
| 绑定/解绑     | 更新 user_id/bind_status/时间/操作人 | 刷新标签                            |
| 启停        | 更新 status                     | 刷新标签                            |
| API 授权    | 替换关系表集合                       | 刷新标签                            |
| 用户/租户状态变化 | 领域事件                          | 提交后刷新受影响消费者                     |
| 定时对账      | 读取有效状态与授权                     | 校准标签并修复漂移                       |

### 4.5 失败处理

- 同步前预检 Admin API 可达性与 Admin Key。
- 写操作同步失败时本地事务回滚，返回明确错误。
- 用户/租户事件在事务提交后同步；失败时标记 `sync_status=FAILED` 并记录摘要。
- 定时对账重试 `PENDING / FAILED` 或全量漂移检查。
- 所有业务错误使用 `ServiceException` 与统一 `R` 响应。

## 5. 密钥与加密

- AppKey：`ak_` + 24 位随机 URL-safe 字符，全局唯一且删除不复用。
- Secret：32 字节随机值的 URL-safe 字符串。
- AES-GCM：
    - 主密钥来自 `LUCIDX_APIKEY_MASTER_KEY`（Base64 32 字节）
    - 每次随机 12 字节 IV
    - 存储格式 `AK:v1:{Base64(iv + ciphertext + tag)}`
- Secret 只在创建和更新副本响应中返回一次；列表、详情、凭证查询永不返回。
- 审计日志不记录 Secret 或 Authorization 签名头原文。

## 6. 后端接口

### 6.1 API Key

- `GET /system/apikey/page`
- `GET /system/apikey/{id}`
- `POST /system/apikey`
- `PUT /system/apikey`
- `DELETE /system/apikey/{id}`
- `POST /system/apikey/{id}/rotate-secret`
- `GET /system/apikey/{id}/credential`
- `PUT /system/apikey/{id}/bind`
- `PUT /system/apikey/{id}/unbind`
- `PUT /system/apikey/{id}/status`
- `GET /system/apikey/{id}/routes`
- `PUT /system/apikey/{id}/routes`
- `POST /system/apikey/{id}/sync`
- `GET /system/apikey/users`：当前租户 ACTIVE 绑定候选用户

### 6.2 OpenAPI 路由

- `GET /system/apikey/routes/page`
- `POST /system/apikey/routes`
- `PUT /system/apikey/routes`
- `DELETE /system/apikey/routes/{id}`
- `POST /system/apikey/routes/sync`：参数 `confirmAcl=true`、`cleanup=false/true`

### 6.3 调试

- `POST /system/apikey/debug/request`：只接受相对 path，后端代理到配置的 APISIX Gateway，禁止任意 URL/Host 与 SSRF

### 6.4 权限与菜单

- 权限：`system:apikey:list/create/update/delete/authorize/sync/debug`
- 独立菜单：系统管理下新增“API Key”，路由 `/system/apikey`，组件 `system/apikey/index`
- 资源树补齐 MENU/BUTTON/API 行，按钮与接口共享 perms

## 7. 前端设计

### 7.1 页面

- 页签：密钥列表 / API 路由
- 密钥列表列：客户编码、客户名称、AppKey、客户状态、绑定用户、租户、联系人、更新时间、操作
- 工具栏：关键字、状态、绑定状态、刷新、新建 API Key
- 行操作：凭证、更新副本、API 授权、绑定/解绑、启停、签名工具、请求调试、删除
- API 路由表：路由标识、名称、方法、路径、上游、ACL、状态、同步状态、操作

### 7.2 交互

- 新建/编辑右侧抽屉
- 创建成功/更新副本后弹窗展示 Secret 一次，带复制按钮
- 凭证弹窗永不显示 Secret
- 绑定用户只列当前租户 ACTIVE 用户，支持搜索
- API 授权按模块分组多选，支持全选/清空
- 同步 API 路由必须勾选“已知晓未授权 AppKey 将被拒绝”
- 同步结果展示成功/更新/停用/清理/失败明细与逐条错误
- 同步失败行内展示错误与“重新同步”

### 7.3 调试

- 签名工具在前端用 WebCrypto 生成 Date 与 Authorization
- 请求调试通过后端代理发送到 APISIX Gateway，展示状态码、耗时、响应头与截断响应体
- Secret 只存在浏览器内存，不写 localStorage/sessionStorage
- 仅 `system:apikey:debug` 权限显示

### 7.4 状态与响应式

- 骨架加载、空态、错误重试、无权限隐藏
- 移动端工具栏换行、表格横向滚动、抽屉全宽
- 焦点环、Esc 关闭、键盘可操作

## 8. 配置

- `APISIX_ADMIN_URL`：默认 `http://localhost:9180`
- `APISIX_ADMIN_KEY`：APISIX Admin API Key，环境变量注入
- `APISIX_GATEWAY_URL`：默认 `http://localhost:9080`
- `LUCIDX_APIKEY_MASTER_KEY`：Base64 32 字节 AES 主密钥
- 联调前确认 `lucidx-deploy/apisix-cluster/port-forward.ps1` 的 9180/9080 可用
- Admin Key 与主密钥不写入仓库明文

## 9. 测试与验收

### 9.1 后端

- 领域单测：AppKey、Secret、绑定/解绑、启停、删除、乐观锁
- 加密测试：AES-GCM 往返、随机 IV、前缀、错误主密钥
- APISIX 客户端 Stub 测试：Consumer/Credential/Route 请求结构、错误翻译
- PG 集成测试：唯一约束、租户隔离、授权关系、有效标签计算、同步状态

### 9.2 真实 APISIX 联调

1. 创建 API Key → Consumer/Credential 出现
2. 创建并同步 OpenAPI 路由 → 路由带 `hmac-auth + acl`
3. 已授权 AppKey 签名请求 200
4. 未授权 AppKey 请求 403
5. 未绑定/禁用/用户停用/租户停用 403
6. 更新副本后旧 Secret 401、新 Secret 200
7. 删除后 Consumer/Credential 清理，请求失败
8. 停用路由 status=0；勾选清理后表外 managed 路由被删除
9. 签名工具与请求调试复现真实签名结果

### 9.3 前端

- 单测覆盖列表、表单、凭证、轮换、授权、路由同步、调试
- Playwright E2E 覆盖创建密钥 → 建路由 → 授权 → 同步 → 签名调试 → 轮换 → 删除
- 浅色/深色/移动端与浏览器控制台检查

## 10. 不在本轮范围

- AppKey 级限流/配额
- 多 Secret 灰度轮换
- 路由版本审计与回滚
- 租户自定义 OpenAPI 路由
- 自动从 Swagger/OpenAPI JSON 导入路由
