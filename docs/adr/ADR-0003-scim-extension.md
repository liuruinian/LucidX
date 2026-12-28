# ADR-0003：SCIM 开通扩展边界

- 状态：Proposed
- 日期：2026-12-28
- 关联设计：[SaaS 平台成熟化设计](../superpowers/specs/2026-12-24-lucidx-saas-maturity-design.md)

## 上下文

企业客户需要通过 SCIM 自动开通、更新和停用用户。SCIM 是目录同步协议，不是登录协议；把它与 OIDC/SAML 或 BFF 会话混用会导致权限扩大、重复建号和审计缺失。

## 决策

1. 使用 `ScimProvisioner`、`ScimCommand`、`ScimResult` 和 `ScimSyncEvent` 定义独立开通端口。
2. `CREATE` 可以不指定本地用户；`UPDATE` 和 `DEACTIVATE` 必须指定本地用户，避免误更新其他主体。
3. 外部 `externalId` 只在租户和提供方范围内唯一；同步必须幂等并能处理重复、乱序和延迟事件。
4. SCIM 只修改用户开通状态，不自动授予角色、产品包或管理权限。
5. 同步结果只返回稳定原因码，不返回目录原始响应或个人信息。
6. `ScimResult` 必须携带租户和提供方作用域；失败的 `CREATE` 可省略本地用户，但成功结果以及 `UPDATE`/`DEACTIVATE` 必须指定本地用户。

## 阶段 D 已交付

- `IdentityCapability.SCIM`
- `ScimOperation.CREATE/UPDATE/DEACTIVATE`
- `ScimCommand`、`ScimResult`
- `ScimProvisioner`
- `ScimSyncEvent`

## 非目标

- 不实现 SCIM HTTP 端点、Schema 解析或目录分页。
- 不实现组、角色和产品包自动映射。
- 不实现 SCIM 登录或令牌交换。

## 依赖方向

`可选 SCIM 适配器 -> lucidx-identity-spi`；适配器调用 System 的受控用户开通 API，并通过事件记录同步结果。服务间依赖继续限制在 `lucidx-api-*`。

## 功能开关

`lucidx.extensions.identity.scim.enabled`，默认 `false`。必须完成端点鉴权、限流、幂等和审计后才能开启。

## 测试矩阵

| 维度 | 必须覆盖 |
| --- | --- |
| 幂等 | 重复 CREATE/UPDATE/DEACTIVATE 不产生重复用户或重复审计 |
| 顺序 | 乱序、延迟、乱序后到达、并发更新 |
| 租户隔离 | externalId 跨租户重复、跨提供方冲突、未知租户 |
| 状态 | 失败 CREATE 无本地用户、用户不存在、已停用、绑定变化、权限未自动扩大 |
| 安全 | SCIM 令牌轮换、重放、限流、请求体大小、日志脱敏 |
| 恢复 | 失败重试、死信、人工对账、适配器回退 |

## 发布与回退

先对试点租户的测试目录运行 shadow sync，只记录差异不写生产状态；确认后再启用写入。回退时停止 SCIM 写入并排空队列，保留同步事件和用户状态，不得通过回退重新启用已停用用户。

## 可观测性

记录接收、成功、失败、重试和差异数量；指标标签只包含操作、结果和租户规模，不包含 externalId、用户名或邮箱。

## 退出条件

至少一个真实试点目录完成重复、乱序、停用和回退测试，并通过安全与数据保护评审后，才能实施 SCIM 适配器。
