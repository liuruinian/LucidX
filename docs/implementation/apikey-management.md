# API Key 管理

API Key 页面同时维护客户凭证和全局 OpenAPI 路由。凭证归属于当前租户，路由由平台统一维护。APISIX 同步失败时，本地记录保留为待同步或失败状态，页面提供重新同步入口。

## 使用顺序

1. 先在“API 路由”页创建路由，检查 HTTP 方法、路径、上游节点和 ACL 状态。
2. 点击“同步 API 路由”，确认未授权 AppKey 会收到 403，再开始同步。
3. 在“密钥列表”创建 API Key。创建成功后 AppKey 和 Secret 只在弹窗展示一次，关闭后不能通过查询接口恢复 Secret。
4. 绑定当前租户的启用用户，再在“API 授权”中选择可调用的路由。
5. 调用方使用 AppKey 和 Secret 生成 HMAC 签名。调试工具只在浏览器内存中使用 Secret，不保存到页面状态、服务端或日志。

## 状态与危险操作

- 绑定用户、启用状态和授权路由必须同时满足，缺一时网关请求会被拒绝。
- 解绑会将消费者标签收紧，禁用会立即让 AppKey 失效。两项操作都需要二次确认。
- 更新副本会生成新 Secret，旧 Secret 立即失效。请先通知调用方，再确认轮换。
- 删除会先停用本地记录，再由同步租约清理 APISIX Consumer、HMAC 凭证和路由授权。同步失败时保留失败状态，使用“重新同步”继续处理。
- Secret、密钥密文和管理凭据不会在列表、详情、日志或错误消息中展示。

## 查询和页面行为

- 客户编码、名称、AppKey 和联系人支持查询，状态和绑定状态支持组合筛选。
- 查询或路由加载失败时隐藏旧行，重试仍使用上一次已提交的筛选条件。
- 移动端将表格记录改为分行卡片，操作菜单固定在可视区域内，避免被页面边缘裁剪。
- 路由同步结果显示新建、更新、停用、清理和失败数量。失败明细保留路由标识，便于逐项重试。
- 编辑、绑定、解绑、启停、授权、Secret 轮换和删除都会提交页面读取时的版本。另一窗口先完成修改时，旧操作会被拒绝并要求刷新。

## 权限边界

页面查询使用 `system:apikey:list`。创建、编辑、绑定、解绑、轮换和启停使用 `system:apikey:create` 或 `system:apikey:update`。
授权、同步、删除和调试分别使用 `system:apikey:authorize`、`system:apikey:sync`、`system:apikey:delete` 和 `system:apikey:debug`。
服务端仍会检查当前租户归属，不能通过修改路径 ID 读取或写入其他租户的 API Key。

## 升级与回退

先更新全部 System 服务，再更新管理台。无需数据库迁移、Nacos 改动或 IDEA 临时启动参数。APISIX 管理入口必须使用受控的 HTTPS 配置。
回退时先回退前端，再回退 System 服务。保留已产生的同步租约、失败记录和已轮换凭证，不能通过回退版本恢复旧 Secret。

## 回归

前端运行 `npm.cmd run test:unit -- src/views/system/apikey src/composables/useApiKeySign.test.ts`。
后端重点用例为 `ApiKeyServiceIntegrationTest`、`ApiKeySecretCipherTest`、`ApiKeyJsonSupportTest`、`ApiKeyPropertiesTest` 和 `ApisixAdminClientTest`。
APISIX 边界演练使用 `python -u lucidx-deploy/scripts/verify_extension_edge.py`，只连接本机隔离 PostgreSQL、APISIX 和测试上游。
当本机 Docker Desktop 的 `apisix` 命名空间已部署并完成 Admin/Gateway port-forward 时，使用现有 `e2e/apikey.spec.ts` 做浏览器级全链路回归。测试会创建并清理临时路由、Consumer、凭证和授权，不修改 Kubernetes 清单。
