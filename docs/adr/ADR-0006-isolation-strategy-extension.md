# ADR-0006：多隔离策略扩展边界

- 状态：Proposed
- 日期：2026-12-28
- 关联设计：[SaaS 平台成熟化设计](../superpowers/specs/2026-12-24-lucidx-saas-maturity-design.md)

## 上下文

平台首版只实现 PostgreSQL ROW 隔离，但 SPI 已预留 SCHEMA 和 DATASOURCE。若没有描述符校验和策略注册表，错误配置可能在请求阶段才切换物理落点，造成跨租户访问或连接池失控。

## 决策

1. `TenantDescriptor` 在构造时验证模式与物理落点：ROW 不配置落点，SCHEMA 必须提供合法 schema，DATASOURCE 必须提供合法 key。
2. `IsolationStrategyRegistry` 保存不可变策略列表，拒绝重复模式，并对未实现模式失败关闭。
3. ORM Starter 默认注册 ROW 策略；自定义 SCHEMA/DATASOURCE 策略必须与 ROW 共存，除非显式替换 `lxRowIsolationStrategy` Bean。
4. 阶段 D 只交付契约和注册表，不实现 schema 切换、动态数据源、按租户 DDL 或连接池路由。
5. 新策略必须独立完成迁移、连接池、备份恢复和故障演练后才能启用。

## 阶段 D 已交付

- `TenantDescriptor` 构造校验与规范化
- `IsolationStrategyRegistry`
- ORM Starter 策略注册表装配
- ROW 默认策略保持兼容

## 非目标

- 不实现 SCHEMA/DATASOURCE 运行适配器。
- 不修改现有 ROW SQL、租户拦截器或数据库迁移。
- 不新增 Flyway 迁移或部署开关装配。

## 依赖方向

`lucidx-common/lucidx-tenant-spi` 定义纯 Java 契约；`lucidx-orm-spring-boot-starter` 负责 Spring 装配。领域与服务层不得直接依赖具体策略实现。

## 功能开关

- `lucidx.tenant.isolation.schema.enabled`，默认 `false`。
- `lucidx.tenant.isolation.datasource.enabled`，默认 `false`。

开关现阶段保留；对应适配器不存在时开启必须失败关闭。

## 测试矩阵

| 维度 | ROW | SCHEMA | DATASOURCE |
| --- | --- | --- | --- |
| 描述符 | 无物理落点 | 合法 schema、无 dsKey | 合法 dsKey、无 schema |
| 注册表 | 默认可用 | 自定义策略共存 | 自定义策略共存 |
| 失败关闭 | 保持现状 | 未实现模式拒绝 | 未实现模式拒绝 |
| 并发 | 租户上下文清理 | schema 绑定/清理、连接复用 | 数据源选择/清理、连接池隔离 |
| 迁移 | 现有 Flyway | 每租户 DDL 与全局表策略 | 每数据源 Flyway 与版本一致性 |
| 恢复 | 现有备份恢复 | schema 级备份/恢复 | 数据源级备份/恢复与轮换 |
| 故障 | 现有演练 | 切 schema 失败、错租户拒绝 | 连接池耗尽、数据源失效、故障转移 |

## 发布与回退

阶段 D 不改变生产隔离模式。未来启用新策略前必须完成独立 ADR 修订、全量隔离测试和恢复演练。回退时先迁移租户数据并验证一致性，再关闭策略；禁止直接切换 descriptor 落点而不做数据迁移。

## 可观测性

记录策略模式、绑定/清理失败、连接池使用率和数据源健康度；指标不得包含 schema 名、数据源 key 或租户主键等高基数标签。

## 退出条件

至少一个真实试点租户完成目标策略的迁移、并发隔离、备份恢复和故障演练，并通过架构与安全评审后，才能把对应 ADR 改为 Accepted 并实施适配器。
