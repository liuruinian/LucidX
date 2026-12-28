# 架构决策记录（ADR）

本目录记录 LucidX 阶段 D 的企业扩展边界。所有 ADR 当前状态均为 **Proposed**：契约已交付，适配器是否实施由真实试点需求决定。

| ADR | 主题 | 阶段 D 交付物 | 运行状态 |
| --- | --- | --- | --- |
| [ADR-0001](ADR-0001-tenant-identity-provider-extension.md) | 租户身份提供方扩展 | `lucidx-identity-spi` 提供方目录与引用契约 | 默认关闭，未实现适配器 |
| [ADR-0002](ADR-0002-mfa-extension.md) | MFA 扩展 | 挑战、证明、状态事件契约 | 默认关闭，未实现适配器 |
| [ADR-0003](ADR-0003-scim-extension.md) | SCIM 开通 | 命令、结果、同步事件契约 | 默认关闭，未实现适配器 |
| [ADR-0004](ADR-0004-ldap-saml-federation-extension.md) | LDAP/SAML 联邦 | 协议枚举与提供方引用契约 | 默认关闭，未实现适配器 |
| [ADR-0005](ADR-0005-metering-billing-boundary.md) | 计量与账单边界 | `lucidx-metering-spi` 用量、配额、账单只读契约 | 默认关闭，未实现适配器 |
| [ADR-0006](ADR-0006-isolation-strategy-extension.md) | 多隔离策略扩展 | `TenantDescriptor` 校验与策略注册表 | ROW 可用；SCHEMA/DATASOURCE 默认关闭 |

功能开关矩阵与真实试点验收见 [企业扩展操作说明](../ops/EXTENSIONS.md#阶段-d-企业扩展契约默认关闭) 和 [试点验收清单](../ops/PILOT_ACCEPTANCE.md)。
