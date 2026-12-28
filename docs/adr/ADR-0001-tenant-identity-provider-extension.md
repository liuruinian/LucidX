# ADR-0001：租户身份提供方扩展边界

- 状态：Proposed
- 日期：2026-12-28
- 关联设计：[SaaS 平台成熟化设计](../superpowers/specs/2026-12-24-lucidx-saas-maturity-design.md)

## 上下文

现有 OIDC 绑定只维护 `tenant_id + issuer + subject -> user_id` 的精确映射，不支持租户级身份提供方配置、协议适配、元数据生命周期或登录入口编排。直接把这些能力塞进 System 核心会扩大认证边界并使可选协议与核心发布耦合。

## 决策

1. 使用 `lucidx-identity-spi` 的 `IdentityProviderDirectory`、`IdentityProviderRef` 和 `IdentityProtocol` 定义租户级提供方目录端口。
2. 提供方配置、协议断言、凭据和元数据缓存必须由独立适配器实现，不得进入 SPI 值对象。
3. OIDC 保持默认协议；SAML 与 LDAP 必须使用独立适配器和独立开关，不得通过通用“身份适配器”模糊协议差异。
4. 身份解析继续遵循精确映射，不按邮箱自动合并或自动建号。
5. SPI 只表达租户作用域引用，不暴露密码、令牌、私钥、断言或客户端 Secret。
6. `issuer` 必须是绝对分层 URI，禁止 user-info、查询参数和片段；身份引用与绑定事件的 `toString()` 必须脱敏 issuer 和外部主体。

## 阶段 D 已交付

- `IdentityCapability.TENANT_IDP`
- `IdentityProtocol.OIDC/SAML/LDAP`
- `IdentityProviderRef`
- `IdentityProviderDirectory`

## 非目标

- 不实现租户 IdP 管理界面、配置表或元数据拉取。
- 不实现 OIDC/SAML/LDAP 登录流程。
- 不改变现有 BFF Cookie 会话或 API-Key HMAC 认证。
- 不新增 Flyway 迁移。

## 依赖方向

`可选身份适配器 -> lucidx-identity-spi`；适配器通过系统 API 或事件与 Auth/System 协作。服务之间仍只允许 `lucidx-api-*` 编译期依赖，SPI 不得依赖 Spring、ORM、Servlet、Redis 或 Jackson。

## 功能开关

`lucidx.extensions.identity.tenant-idp.enabled`，默认 `false`。该名称现阶段保留；未实现适配器前不得接入运行装配。

## 测试矩阵

| 维度 | 必须覆盖 |
| --- | --- |
| 租户隔离 | 跨租户提供方不可见、不可解析、不可绑定 |
| 协议校验 | OIDC issuer 规范化、绝对 URI 与凭据/查询/片段拒绝、SAML 元数据信任链、LDAP TLS 与主机白名单 |
| 生命周期 | 停用、过期、密钥/证书轮换、元数据刷新失败 |
| 绑定安全 | 重复绑定、未知 subject、停用用户、撤销绑定 |
| 失败关闭 | 提供方不可用、断言无效、时钟偏差、重放 |
| 审计与脱敏 | 绑定变更审计；日志与 `toString()` 不含 issuer 原文、外部主体、断言、令牌、私钥或 Secret |
| 恢复 | 适配器回退后保留绑定与审计，不自动扩权 |

## 发布与回退

先在隔离试点租户启用，完成元数据校验、登录负向用例和审计核对后再扩大范围。回退时先停用登录入口，再关闭开关并恢复原认证路径；保留提供方配置与绑定历史，不得通过回退恢复已撤销权限。

## 可观测性

记录提供方解析成功/失败、延迟和原因码；指标标签只允许协议、结果和租户规模等低基数字段。身份主体、issuer 原文和断言不得进入日志。

## 退出条件

至少一个真实试点租户完成提供方接入、证书轮换、失败关闭和回退演练，并通过独立安全评审后，才能把本 ADR 改为 Accepted 并排期适配器实现。
