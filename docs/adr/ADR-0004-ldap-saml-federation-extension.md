# ADR-0004：LDAP/SAML 联邦扩展边界

- 状态：Proposed
- 日期：2026-12-28
- 关联设计：[SaaS 平台成熟化设计](../superpowers/specs/2026-12-24-lucidx-saas-maturity-design.md)

## 上下文

LDAP 与 SAML 都是常见企业身份源，但协议、信任模型和运维方式差异明显。若在核心登录服务中同时实现两套协议，会把证书轮换、目录查询和断言校验风险带入所有租户。

## 决策

1. 使用 `IdentityProtocol.LDAP/SAML` 和 `IdentityProviderRef` 表达协议类型与租户提供方引用。
2. SAML 适配器负责签名、issuer、audience、recipient、时间窗口、重放和证书轮换校验。
3. LDAP 适配器负责 TLS、主机白名单、绑定账号、查询注入防护、分页上限和连接超时。
4. 两种协议必须独立打包、独立开关、独立测试矩阵和独立回退流程。
5. SPI 不保存目录密码、私钥、SAML 断言或原始 LDAP 响应。

## 阶段 D 已交付

- `IdentityCapability.LDAP/SAML`
- `IdentityProtocol.LDAP/SAML`
- `IdentityProviderRef`

## 非目标

- 不实现 SAML SP/IdP 元数据管理或 LDAP 目录浏览器。
- 不实现通用目录同步、组嵌套或自动授权。
- 不修改现有 OIDC 绑定和本地用户模型。

## 依赖方向

`可选 LDAP/SAML 适配器 -> lucidx-identity-spi`；适配器通过受控 API 解析本地用户，通过审计事件记录结果。SPI 不得依赖 Spring Security、HTTP 客户端或 XML/JSON 实现。

## 功能开关

- `lucidx.extensions.identity.ldap.enabled`，默认 `false`。
- `lucidx.extensions.identity.saml.enabled`，默认 `false`。

两个开关必须独立生效；任一适配器缺失或配置不完整时禁止开启对应开关。

## 测试矩阵

| 维度 | SAML | LDAP |
| --- | --- | --- |
| 信任 | 签名、证书链、issuer、audience、recipient | TLS、主机白名单、CA、绑定账号 |
| 输入 | XML 大小、DTD/XXE、断言重放、时钟偏差 | 查询注入、DN 规范化、分页上限、结果大小 |
| 生命周期 | 证书轮换、元数据刷新、IdP 停用 | 目录轮换、账号停用、连接池耗尽 |
| 授权 | subject 精确映射、不自动扩权 | subject 精确映射、不自动扩权 |
| 失败 | 非法断言、未知主体、重放 | 目录不可达、超时、错误绑定 |
| 审计 | 不记录断言或证书私钥 | 不记录目录密码或原始响应 |

## 发布与回退

先在隔离试点租户启用，完成证书/账号轮换和失败关闭测试。回退时先停用联邦登录入口，再关闭对应协议开关；保留绑定、审计和轮换记录，不得通过回退恢复已撤销身份。

## 可观测性

记录协议解析成功/失败、延迟、证书剩余有效期和目录连接健康度；指标不得包含断言 ID、DN、用户名或邮箱。

## 退出条件

至少一个真实企业试点分别完成所选协议的接入、轮换、失败关闭和回退演练，并通过独立安全评审后，才能实施适配器。
