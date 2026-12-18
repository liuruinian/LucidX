# LucidX 登录体验与认证安全重建设计

- 日期：2026-12-16
- 状态：已实施，本地验收完成
- 范围：登录页 UI/UX、BFF 会话层、PKCE 授权码登录、安全加固、自动化测试与渗透测试

## 1. 背景与现状

当前登录页已具备基础双栏布局，但仍是功能骨架：缺少密码显隐、记住租户/用户名、字段级校验、Caps Lock 提示、限流反馈、会话过期说明与完整的无障碍体验。

认证链路存在三个关键风险：

1. 浏览器通过 `VITE_AUTH_CLIENT_SECRET` 持有客户端密钥，无法真正保密。
2. Access Token 与 Refresh Token 持久化在 `localStorage`，易受 XSS 与恶意脚本窃取。
3. 登录接口没有独立限流、账号枚举防护、刷新令牌撤销与完整审计；当前登出只处理 Access Token 黑名单。

本轮目标：在保持 LucidX 企业级多租户权限模型不变的前提下，重建登录体验，并将浏览器认证迁移到 BFF + PKCE + HttpOnly Cookie。

## 2. 已确认决策

| 决策     | 结论                                                   |
|--------|------------------------------------------------------|
| 安全架构   | 独立 BFF + Authorization Code + PKCE + HttpOnly Cookie |
| BFF 位置 | 新增独立 `lucidx-bff` 服务，不并入网关或授权服务                      |
| 登录页托管  | 保留现有 Vue SPA 登录页，通过 BFF 适配标准 PKCE 授权码流程              |
| 视觉方向   | Framed Sheet Workspace 的“框架式身份入口”                    |
| 租户识别   | 保留租户编码；记住上次租户与用户名，不保存密码                              |
| 账号能力   | 本轮不含自助找回密码与 MFA；提供联系租户管理员入口                          |
| 令牌存储   | 令牌仅存 BFF Redis 会话；浏览器只持有会话 Cookie                    |
| 旧密码模式  | 仅保留服务端测试/兼容，不暴露给浏览器，稳定后移除 Web 客户端                    |

## 3. 视觉与交互设计

### 3.1 设计语言

延续已建立的 Framed Sheet Workspace 视觉系统：

- 浅色框架、白色工作页、深青蓝品牌色、近黑主操作。
- IBM Plex Sans / IBM Plex Mono 字体体系。
- 细线、网格、明确的信息层级与克制阴影。
- 不使用渐变、玻璃卡片、插画或空泛营销标语。
- 左侧使用“租户边界 / 权限树”抽象纹样表达产品特征，不使用通用图标堆叠。

### 3.2 页面结构

桌面端：

- 左侧约 44%：品牌标识、安全叙事、三项能力证明（租户隔离、产品包权限池、资源授权与审计）。
- 右侧约 56%：登录工作页，包含标题、表单、帮助入口、主题切换与页脚。
- 1024px 以下逐步压缩左侧内容；960px 以下切换为单栏，仅保留品牌标识与表单。
- 390px 移动端保证字段、按钮与错误提示不溢出，触控热区不小于 44px。

### 3.3 表单与状态

字段顺序：

1. 租户编码
2. 用户名
3. 密码

交互要求：

- 密码支持显示/隐藏，检测 Caps Lock 并提示。
- 支持密码管理器与浏览器自动填充。
- “记住租户和用户名”仅保存非敏感标识，不保存密码。
- 生产环境不默认填充 `platform/admin`；开发提示仅在 DEV 模式出现。
- 提交前校验必填，失焦校验格式；错误聚焦首个无效字段。
- 提交中禁用重复点击，按钮显示“正在安全登录…”。
- 认证失败统一提示，不区分租户、用户、密码是否正确。
- 429 显示冷却倒计时与 `Retry-After`，冷却结束前禁止重复提交。
- 网络异常、服务暂不可用、会话过期使用不同文案与恢复建议。
- 登录成功后保留同源 `redirect` 回跳；拒绝 `//`、反斜杠、控制字符与跨站地址。

### 3.4 帮助与无障碍

- 提供“无法登录？联系租户管理员”帮助弹窗，说明需要提供的租户编码、用户名与发生时间，不要求用户提供密码。
- 语义化 label、`aria-invalid`、`aria-describedby`、`role="alert"`。
- 完整键盘操作、清晰焦点环、足够对比度。
- 尊重 `prefers-reduced-motion`，避免无功能动效与布局跳动。

## 4. 认证与会话架构

### 4.1 组件职责

- `lucidx-fe`：登录 UI、CSRF Token 读取、会话状态展示；不持有 OAuth2 Token 或客户端密钥。
- `lucidx-bff`：PKCE/state/nonce 管理、凭证提交适配、令牌交换、Redis 会话、刷新轮换、限流、审计、登出撤销、业务 API 反向代理。
- `lucidx-auth`：SAS 授权服务器；新增 BFF 客户端与 BFF 登录适配端点，复用现有租户/用户/BCrypt/权限快照校验。
- `lucidx-gateway`：新增 `/bff/**` 路由；继续承担 JWT 验签、租户上下文、权限与业务限流。
- `lucidx-system`：继续提供用户、租户、权限快照与 session_version 校验。

### 4.2 登录数据流

1. SPA 获取预认证 CSRF Token。
2. 用户提交租户编码、用户名、密码与 CSRF Token 到 `/bff/auth/login`。
3. BFF 校验 CSRF、Origin、限流与参数长度，生成 `state`、`nonce`、PKCE verifier/challenge。
4. BFF 将 PKCE 参数与凭证交给 SAS 的 BFF 登录适配端点。
5. SAS 复用现有认证逻辑校验租户、用户与密码，签发一次性 authorization code。
6. BFF 在标准 `/oauth2/token` 端点使用 authorization code + PKCE verifier 换取 Access Token 与 Refresh Token。
7. BFF 校验 state/nonce（如有 ID Token），将令牌与用户快照写入 Redis，生成新的 session ID。
8. BFF 返回用户资料并设置 HttpOnly 会话 Cookie；SPA 拉取导航并进入目标页。

### 4.3 Cookie 与会话

生产环境 Cookie：

- 名称：`__Host-lx_session`
- 属性：`HttpOnly`、`Secure`、`SameSite=Lax`、`Path=/`、无 Domain
- 值：高熵随机 session ID，不使用 JWT 作为会话标识

开发环境可使用非 Secure 的本地 Cookie，但必须通过 profile 显式区分，生产配置禁止降级。

会话策略：

- 空闲 30 分钟，最长 12 小时。
- 登录成功销毁预认证会话并轮换 session ID，防会话固定。
- Access Token 临近过期时 BFF 单飞刷新，轮换 Refresh Token 与 session ID。
- 检测 Refresh Token 重复使用时撤销整条会话并记录安全事件。
- 会话过期后 SPA 跳转登录页并展示明确原因。

### 4.4 业务请求代理

SPA 将业务请求发送至 `/bff/api/**`：

1. BFF 校验会话、CSRF（状态变更请求）与路径白名单。
2. BFF 注入 Access Token，转发至现有网关的 `/system/**` 或 `/api/**`。
3. 网关继续执行 JWT 验签、租户上下文、权限、限流与头净化。
4. BFF 将响应与 traceId 返回 SPA，不缓存认证响应。

BFF 只允许固定上游与路径白名单，禁止客户端指定任意 Host、URL 或协议，防止 SSRF 与开放代理。

### 4.5 限流、审计与错误

限流：

- 维度：IP、IP + 租户 + 用户名。
- 失败递增冷却，返回 429 与 `Retry-After`。
- 不提供永久锁定，避免攻击者利用锁定实施 DoS。
- 只信任来自网关的代理地址，忽略客户端伪造的转发头。

防枚举：

- 所有凭证失败返回相同业务错误与文案。
- 未知用户执行 dummy BCrypt 校验，缩小响应时间差。
- 不返回租户是否存在、用户是否存在、角色/权限详情。

审计：

- 事件：登录成功、凭证失败、限流、刷新成功/失败、Refresh Token 重用、登出、撤销失败。
- 字段：tenantCode、脱敏用户名、userId（可知时）、IP/UA 哈希、结果码、traceId、时间。
- 严禁记录密码、Cookie、Access Token、Refresh Token、client secret。

统一错误码：

- `AUTH_INVALID_CREDENTIALS`
- `AUTH_RATE_LIMITED`
- `AUTH_SERVICE_UNAVAILABLE`
- `AUTH_SESSION_EXPIRED`
- `AUTH_CSRF_REJECTED`
- `AUTH_LOGOUT_REVOKE_FAILED`

前端只展示用户可理解文案与 traceId，不透传 SAS/Feign 内部错误。

### 4.6 登出与撤销

1. BFF 调用 SAS 撤销端点使 Refresh Token 失效。
2. BFF 调用网关登出端点将当前 Access Token 的 jti 加入黑名单。
3. BFF 删除 Redis 会话与 Cookie。
4. 撤销失败时记录安全事件并告警；浏览器本地会话仍清理，但监控必须可见。

### 4.7 安全头与密钥

- 认证接口与会话接口：`Cache-Control: no-store`。
- 生产：HSTS、CSP、`X-Content-Type-Options: nosniff`、`Referrer-Policy`、`Permissions-Policy`、`frame-ancestors 'none'`。
- 删除前端 `VITE_AUTH_CLIENT_SECRET`。
- BFF 客户端密钥仅从环境变量/Nacos 注入；生产使用默认开发密钥时拒绝启动。
- 旧 Web 密码模式客户端在稳定迁移后移除或禁用。

## 5. 测试设计

### 5.1 后端与 BFF

- PKCE verifier/challenge、state、nonce 校验与过期。
- authorization code 一次性使用与重放拒绝。
- CSRF、Origin、Session Fixation、Cookie 属性。
- 限流、`Retry-After`、dummy BCrypt、通用错误。
- 刷新单飞、Refresh Token 轮换与重用检测。
- 登出 Refresh Token 撤销与 Access Token 黑名单。
- 会话空闲/绝对过期、Redis 故障失败关闭。
- 代理路径白名单、固定上游、响应头与敏感信息脱敏。

### 5.2 前端

- 字段校验、密码显隐、Caps Lock、记住标识。
- 错误聚焦、429 倒计时、网络异常、会话过期。
- redirect 同源校验与开放重定向拒绝。
- 键盘操作、明暗主题、移动端无溢出。
- `localStorage` 中不存在 Access/Refresh Token。
- 构建产物不存在 `VITE_AUTH_CLIENT_SECRET` 或客户端密钥。

### 5.3 E2E

- 真实 BFF/SAS/网关/Redis 链路登录、刷新、硬刷新、登出。
- 登录失败、限流、会话过期、CSRF 拒绝。
- 登录后权限导航与越权访问拒绝。
- 撤销后旧 Access Token 与 Refresh Token 均不可用。

### 5.4 渗透测试

仅在本地或明确授权的测试环境执行：

- OWASP ZAP baseline + active scan。
- 手工验证暴力破解、凭证填充、用户枚举、SQLi/XSS、CSRF、会话固定、Cookie/TLS、点击劫持、CORS、开放重定向、令牌重放、Refresh Token 重用、SSRF、请求走私与安全头。
- 检查日志、审计事件、前端产物与浏览器存储的敏感信息。

验收门槛：

- Critical/High 漏洞为 0；中风险有修复或明确接受记录。
- 浏览器仅持有 HttpOnly 会话 Cookie。
- 限流、通用错误、CSRF、会话撤销、安全头全部生效。
- 登录主流程满足 WCAG 2.1 AA 关键要求。
- 1440/1024/390px 与 light/dark 截图复核无溢出、无控制台错误。

## 6. 上线与回滚

1. 部署 SAS BFF 客户端与登录适配端点、BFF 服务、网关 `/bff/**` 路由。
2. 保持旧密码模式仅服务端可用，完成联调、自动化测试与渗透测试。
3. 通过功能开关切换前端到 BFF 登录，观察成功率、延迟、限流、刷新与撤销指标。
4. 稳定后移除旧 Web 客户端密钥、前端直连 `/oauth2/**` 与 `localStorage` 会话代码。

回滚原则：只回滚 BFF/SAS 新版本或关闭登录功能开关，不退回“浏览器内置密钥 + localStorage Token”的不安全模式。

## 7. 不在本轮范围

- 自助找回密码。
- MFA / TOTP / 短信验证。
- 邮箱自动识别租户。
- 第三方社交登录。
- 登录审计查询 UI。
- 生产环境未经授权的渗透测试。

## 8. 主要影响文件

### 前端

- `lucidx-fe/src/views/LoginView.vue`
- `lucidx-fe/src/stores/auth.ts`
- `lucidx-fe/src/api/auth.ts`
- `lucidx-fe/src/api/authClient.ts`
- `lucidx-fe/src/api/http.ts`
- `lucidx-fe/src/router/index.ts`
- `lucidx-fe/src/views/LoginView.test.ts`
- `lucidx-fe/src/stores/auth.test.ts`
- `lucidx-fe/e2e/auth.spec.ts`
- `lucidx-fe/e2e/helpers.ts`
- `lucidx-fe/.env.example`

### 后端

- 新增 `lucidx-services/lucidx-bff`
- `lucidx-services/lucidx-auth/src/main/java/com/lucidx/auth/config/LxAuthorizationServerConfiguration.java`
- `lucidx-services/lucidx-auth/src/main/java/com/lucidx/auth/config/LxAuthProperties.java`
- 新增 SAS BFF 登录适配端点与相关测试
- `lucidx-services/lucidx-gateway/src/main/java/com/lucidx/gateway/auth/LxLogoutController.java`
- `lucidx-deploy/nacos/config/lucidx-gateway.yaml`
- `lucidx-deploy/nacos/config/lucidx-bff.yaml`
- 根 `pom.xml` 与相关构建配置

### 文档

- `docs/plans/2026-12-14-LucidX-progress.md`
- `docs/DDD-COLA架构编程规范.md`
- `README.md`

## 9. 实施与验收记录（2026-12-16）

### 9.1 已落地能力

- 新增独立 `lucidx-bff`：PKCE/state/nonce 编排、SAS 登录适配、Redis 会话、CSRF、Origin、可信代理 IP、固定窗口限流、认证审计、刷新轮换、撤销与 `/bff/api/**` 业务代理。
- SAS 新增 BFF 客户端与 `/internal/bff/authorize`，授权码携带 PKCE challenge；token endpoint 支持 authorization code、refresh token、client credentials 与兼容 password grant。
- 网关新增 `/bff/**` 路由与 public path；JWT 验签、租户上下文、权限、黑名单与头净化继续由网关承担。
- 前端切换到 BFF Cookie 会话：删除浏览器 OAuth2 客户端密钥与 Token 持久化，业务请求统一走 `/bff/api`，CSRF Token 仅保存在内存，硬刷新通过 `/bff/auth/session` 恢复。
- 登录页按 Framed Sheet Workspace 重做，支持 light/dark、1024/390px 响应式、密码显隐、Caps Lock、记住非敏感标识、字段校验与错误聚焦、429 倒计时、同源 redirect、帮助弹窗与无障碍语义。
- 生产配置闸门：`prod`/`production` profile 拒绝默认 BFF 密钥、空内部令牌、非 Secure Cookie 与非 `__Host-` 会话 Cookie。

### 9.2 自动化验证

| 项                                                   | 结果                                                                   |
|-----------------------------------------------------|----------------------------------------------------------------------|
| 后端 `lucidx-auth` / `lucidx-bff` / `lucidx-gateway`  | 全部通过；auth 13、BFF 27、gateway 11 个用例                                   |
| 前端单元测试                                              | 32 个文件 / 110 个用例通过                                                   |
| 前端 `lint` / `type-check` / `format:check` / `build` | 全部通过                                                                 |
| Playwright 全量 E2E                                   | 10 passed（登录/硬刷新/HttpOnly Cookie/CSRF/跨站 Origin/登出失效 + 既有业务链路）       |
| 真实浏览器                                               | 1440×900、1024×768、390×844 与 light/dark 通过；无页面溢出、无 JS 控制台错误；真实登录/退出通过 |
| Nacos 配置发布                                          | 6 个 Data ID 全部发布并回读校验一致                                              |

### 9.3 渗透测试

- OWASP ZAP 2.17.1 baseline：High 0、Low 0、Medium 1（开发态 `style-src 'unsafe-inline'`）。
- OWASP ZAP full/active scan：High 0、Low 0、Medium 2（`style-src 'unsafe-inline'`、本地 HTTP Only Site）。
- Medium 接受理由：本地 Vite 开发态与 Reka 动态样式需要 inline style；本地验收使用 HTTP。生产必须启用 HTTPS、Secure Cookie 与 HSTS，并在静态服务器/Ingress 侧评估更严格 CSP nonce/hash 策略。
- 手工验证：错误密码与未知用户返回完全相同文案；CSRF 缺失 403；跨站 Origin 403；登出后 session 与业务接口 401；匿名 session 401 并清理 Cookie；安全头齐全；临时 debug 端点已封闭。
- 扫描与报告保留在 `lucidx-fe/test-results/zap/`（本地验收产物，不提交）。

### 9.4 上线闸门

1. 生产注入非默认 `BFF_AUTH_CLIENT_SECRET` 与 `INTERNAL_API_TOKEN`。
2. 设置 `BFF_COOKIE_SECURE=true`、`BFF_SESSION_COOKIE_NAME=__Host-lx_session`。
3. 将 `BFF_TRUSTED_PROXIES` 配置为实际网关/Ingress 地址，禁止信任任意客户端转发头。
4. 静态站点与 Ingress 配置 CSP、HSTS、nosniff、frame-ancestors、Referrer/Privacy Policy。
5. 观察登录成功率、429、刷新失败、撤销失败与审计事件；稳定后禁用旧 Web password client。
6. 回滚只回滚 BFF/SAS 新版本或关闭登录功能，不退回浏览器内置密钥 + localStorage Token 的不安全模式。
