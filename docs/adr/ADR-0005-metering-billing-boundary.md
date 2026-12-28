# ADR-0005：计量与账单域边界

- 状态：Proposed
- 日期：2026-12-28
- 关联设计：[SaaS 平台成熟化设计](../superpowers/specs/2026-12-24-lucidx-saas-maturity-design.md)

## 上下文

SaaS 平台最终需要租户用量采集、配额中心和账单只读视图。若把这些能力写入 System 核心，会让用户、权限和 API-Key 域承担计费耦合，并增加支付数据与核心数据的合规边界。

## 决策

1. 使用独立 `lucidx-metering-spi` 定义用量、配额和账单只读契约。
2. `UsageRecorder` 接收租户作用域的不可变用量事件，金额和数量统一使用 `BigDecimal`。
3. `QuotaCenter` 只返回配额决策和稳定原因码，不暴露内部累计明细。
4. `BillingSummaryReader` 只返回月度账单只读模型，不提供支付、订阅、发票或银行卡能力。
5. 计量与账单实现必须独立部署、独立迁移、独立开关和独立审计。

## 阶段 D 已交付

- `UsageEvent`、`UsageRecorder`
- `QuotaWindow`、`QuotaDefinition`、`QuotaDecision`、`QuotaCenter`
- `BillingLine`、`BillingSummary`、`BillingSummaryReader`

## 非目标

- 不实现支付、订阅、发票、税费、账期或退款。
- 不实现用量存储、聚合任务、配额扣减或账单生成。
- 不在 System 核心表中增加账单字段。
- 不新增 Flyway 迁移。

## 依赖方向

`可选计量/账单适配器 -> lucidx-metering-spi`；核心服务只发布用量事件或调用稳定端口。SPI 必须保持纯 Java，不得依赖 Spring、ORM、消息中间件、Jackson 或服务实现。

## 功能开关

- `lucidx.extensions.metering.enabled`，默认 `false`。
- `lucidx.extensions.billing.enabled`，默认 `false`。

账单开关不得先于计量数据质量和对账能力启用。

## 测试矩阵

| 维度 | 必须覆盖 |
| --- | --- |
| 用量 | 幂等、重复、延迟、乱序、跨租户、非正数量 |
| 配额 | 并发累计、窗口边界、超限、失败关闭、原因码稳定 |
| 账单 | BigDecimal 精度、币种一致、金额合计、只读语义 |
| 数据保护 | subjectId 脱敏、日志不含用户级明细、导出授权 |
| 对账 | 事件丢失、重复计费、聚合差异、人工重放 |
| 回退 | 关闭采集不丢事件，关闭账单不改变已生成只读历史 |

## 发布与回退

先 shadow 采集并核对用量差异，再启用配额，最后启用账单只读视图。回退顺序相反；保留事件、对账和账单历史，不得通过回退删除已确认用量或重复计费。

## 可观测性

记录接收量、重复量、聚合延迟、配额拒绝量、账单生成差异和对账结果；指标标签只允许指标码、结果、币种和租户规模等低基数字段。

## 退出条件

真实试点租户完成至少一个完整计费周期的用量对账、配额并发测试和账单只读验收，并通过财务、安全与数据保护评审后，才能实施适配器。
