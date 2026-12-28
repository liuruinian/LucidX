# ADR-0002：MFA 扩展边界

- 状态：Proposed
- 日期：2026-12-28
- 关联设计：[SaaS 平台成熟化设计](../superpowers/specs/2026-12-24-lucidx-saas-maturity-design.md)

## 上下文

LucidX 已有密码、OIDC 绑定、BFF 会话和 API-Key HMAC，但没有多因素认证。MFA 涉及一次性挑战、防重放、限流、恢复码和审计，直接进入核心登录链路会提高所有租户的认证风险。

## 决策

1. 使用 `MfaService`、`MfaChallenge`、`MfaProof` 和 `MfaStateChangedEvent` 定义独立 MFA 端口。
2. 支持 `TOTP`、`WEBAUTHN` 和 `RECOVERY_CODE` 三种方法；恢复码必须一次性、有界尝试并单独审计。
3. MFA 只增强用户登录或管理操作，不替代 API-Key HMAC，也不改变 OpenAPI 认证协议。
4. 挑战、证明和恢复码不得进入日志、指标、审计正文或事件载荷。
5. MFA 适配器必须支持租户级开关和用户级 enrollment 状态。
6. `MfaProof` 必须携带租户和用户作用域；验证实现必须确认其与挑战作用域一致，`toString()` 必须始终脱敏证明内容。

## 阶段 D 已交付

- `IdentityCapability.MFA`
- `MfaMethod`
- `MfaChallenge`、`MfaProof`
- `MfaService`
- `MfaStateChangedEvent`

## 非目标

- 不实现 TOTP 种子保管、WebAuthn 凭据注册或恢复码生成。
- 不修改 BFF 登录页面或 Auth 令牌签发流程。
- 不实现设备信任、风险评分或自适应认证。

## 依赖方向

`可选 MFA 适配器 -> lucidx-identity-spi`；认证编排通过稳定 API/事件调用适配器。SPI 保持纯 Java，不依赖安全框架或持久化实现。

## 功能开关

`lucidx.extensions.identity.mfa.enabled`，默认 `false`。适配器未实现或装配不完整时禁止开启。

## 测试矩阵

| 维度 | 必须覆盖 |
| --- | --- |
| 挑战 | 过期、重复使用、跨租户、跨用户、错误方法 |
| 验证 | 证明租户/用户与挑战不一致、错误证明、暴力尝试、限流、锁定、并发验证 |
| 恢复 | 恢复码一次性、耗尽、重新生成、撤销 |
| 设备 | WebAuthn challenge、签名校验、凭据撤销 |
| 审计 | enrollment、成功、失败、恢复码使用；不记录证明 |
| 回退 | 关闭 MFA 后保留 enrollment 状态，不恢复已撤销设备 |

## 发布与回退

先在一个企业租户的试点账号启用，覆盖正常、失败、锁定和恢复路径。回退时关闭开关并恢复原登录路径；已生成的挑战和恢复码必须失效，保留审计和设备撤销记录。

## 可观测性

指标覆盖挑战签发量、验证成功率、失败原因、锁定次数和恢复码使用量；不得使用用户 ID、设备 ID 或证明摘要作为标签。

## 退出条件

真实试点账号完成 TOTP/WebAuthn 至少一种主方法及恢复流程，通过安全评审和回退演练后，才能实施适配器。
