# 生产安全与签名密钥操作

## 适用范围

正式部署显式指定 `SPRING_PROFILES_ACTIVE=prod`，同样的校验适用于 `production` 和 `cloud`。无 profile 的本地默认运行允许临时 RSA，重启即失效。生产环境禁止使用本地默认 profile。每个服务启动都要求对应的 `lucidx.smoke.marker` 精确匹配服务名、Data ID 和实际 Nacos 配置分组。默认分组为 `LUCIDX`。这个标记证明取到了预期配置，不能证明配置中心的身份或传输安全。

按 [托管环境模板](../../lucidx-deploy/cloud.env.example) 从密钥管理系统注入。先按依赖关系准备 PostgreSQL、持久化 Redis Cluster、Nacos namespace、内部 TLS 和允许列表。生产接入层仅暴露前端及授权的公共路径。禁止把 System、内部 Feign、APISIX Admin、Redis 或 Nacos 控制台暴露给终端用户。独立校验 TLS 和防火墙，应用启动校验并未覆盖底层网络。

| 用途      | 设置与校验                                                                                                                                                                                                                    |
|---------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 内部调用    | 四服务配置同一个 `INTERNAL_API_TOKEN`。System 必须启用 `/internal/` 的校验。Gateway 不转发内部路径。                                                                                                                                              |
| 授权      | `AUTH_ISSUER` 在四服务保持相同，必须为 HTTPS。`AUTH_JWKS_URI`、`BFF_AUTH_JWKS_URI`、`JWT_JWK_SET_URI` 指向 Auth 的 HTTPS 公钥端点。客户端分别使用 `AUTH_WEB_CLIENT_SECRET`、`AUTH_SERVICE_CLIENT_SECRET`、`BFF_AUTH_CLIENT_SECRET`。Auth 与 BFF 的同名设置必须相符。 |
| 浏览器     | `AUTH_WEB_REDIRECT_URI`、`AUTH_WEB_POST_LOGOUT_URI` 和 `BFF_AUTH_REDIRECT_URI` 为 HTTPS。授权码必须使用 PKCE。设置 `BFF_COOKIE_SECURE=true`，Cookie 名以 `__Host-` 开头。`BFF_ALLOWED_ORIGINS` 填精确 HTTPS 来源，不能带路径、查询串或通配符。                   |
| 审计      | Auth、BFF 在确认 Redis 持久化和恢复演练后才能置 `AUDIT_REDIS_DURABILITY_CONFIRMED=true`。该标记不能替代实际持久化。                                                                                                                                    |
| API-Key | System 单独使用 `APISIX_ADMIN_KEY`。`LUCIDX_APIKEY_MASTER_KEY` 是 32 个随机字节的标准 Base64，必须备份至受控密钥库。更换前要完成存量密文重加密与恢复验证。                                                                                                            |
| 签名      | `AUTH_JWK_FILE` 指向只读文件。Compose 使用宿主机绝对路径 `AUTH_JWK_HOST_FILE`，只挂载给 Auth。可选 `AUTH_ACTIVE_KID` 固定签名密钥的 ID，与文件中唯一私钥对应。                                                                                                      |

内部令牌和客户端密钥至少 32 个字符，均须使用独立的高熵随机值。禁止把散列、密钥或真实端点放入模板、请求日志和 CI 输出。默认只为 Web 开放授权码与刷新。为了隔离旧测试保留双重开关，生产校验会拒绝未明确启用的 password grant。正式接入禁止开启该旧授权方式，参照 [OAuth 2.0 安全最佳实践 $2.4](https://www.rfc-editor.org/rfc/rfc9700#section-2.4)。

## 首次生成和滚动轮换

使用 Auth 模块构建出的可执行 JAR，或由组织的密钥管理系统生成符合要求的 JWK Set。以下命令仅做离线操作。先创建并核验受限父目录，Linux 仅密钥管理员可访问，Windows 先限制父目录 ACL。每次输出必须指向未存在的子目录，严禁在仓库或共享日志目录创建。示例采用 PowerShell。

```powershell
$authJar = (Get-ChildItem lucidx-services/lucidx-auth/target/lucidx-auth-*.jar | Select-Object -First 1).FullName
$initial = Join-Path $env:LX_SECURE_DIRECTORY 'initial'
$rotation = Join-Path $env:LX_SECURE_DIRECTORY 'rotation'
java -jar $authJar prepare-keys $initial
if ($LASTEXITCODE) { throw 'initial bundle failed' }
java -jar $authJar prepare-keys $rotation (Join-Path $initial 'active.jwks')
if ($LASTEXITCODE) { throw 'rotation bundle failed' }
```

初次只需第一条 Java 命令，使用 `initial/active.jwks`。第二条命令在下一次轮换时执行，输入为当前生效的完整签名文件。工具通过 Nimbus 创建 3072 位 RSA 密钥和随机 `kid`。外部文件接受单个 RSA JWK 或不超过 256 KiB 的 JWK Set，最少 2048 位、RS256、唯一 `kid`、恰好一把签名私钥。加载时检查用途和公私钥匹配，错误不回显原始内容。每次变更必须滚动重启，服务不热读文件。`kid` 的选键语义见 [RFC 7517 $4.5](https://www.rfc-editor.org/rfc/rfc7517#section-4.5)。

| 顺序 | 文件             | 操作与验证                                                                         |
|----|----------------|-------------------------------------------------------------------------------|
| 1  | `prepare.jwks` | 保留旧签名私钥，预发布新公钥。全部副本切换后查看每个 `/oauth2/jwks` 的 `kid` 集合，只应包含公钥。检查下游缓存传播。         |
| 2  | `active.jwks`  | 使用新私钥，保留历史公钥。若设置了 `AUTH_ACTIVE_KID`，同步改为新 ID。验证新旧令牌可跨副本使用，记录最后一次旧密钥签发时间。      |
| 3  | `retired.jwks` | 仅保留新密钥。所有旧签名令牌的最长有效期、时钟偏差及下游缓存窗口均已结束后，再滚动替换。当前访问令牌默认有效 2 小时，实际以部署配置和其他签名令牌为准。 |

轮换中需要回退签发时使用 `prepare.jwks` 并恢复旧 `kid`，保留新公钥直到所有已签发令牌过期。疑似私钥泄漏时立即停用相应密钥并执行应急吊销，不沿用常规重叠窗口。所有轮换文件都含私钥，不得发给验签方。签名私钥的备份与销毁按组织策略执行。

## 网关与会话边界

验签 WebFilter 先校验 issuer、过期时间、主体和 jti，再检查 Redis 黑名单。缓存以令牌摘要查找，每次命中仍核验过期时间和撤销状态。受保护路由按 JWT 的租户和主体组合计数。仅注册的 `lucidx-service` 客户端且受众匹配时可进入独立机器桶，机器桶不赋予用户权限。灰度只用已认证租户。`X-Tenant-ID` 不能切换限流或灰度身份。System 在 `/system/**` 的 Web 适配层重新读取租户，要求 ROW、租户身份一致、未过期且 `tsv` 与当前 `sessionVersion` 一致。权限变化返回业务码 1103，需重新登录。

公开路由默认按直连地址计数。`GATEWAY_TRUSTED_PROXIES` 与 `BFF_TRUSTED_PROXIES` 仅接受逗号分隔的具体 IP。代理逐跳清理并追加实际对端，服务由右向左取首个非可信节点。多条、超长或格式不合法的链回退到直连地址，连接端信息缺失时进入共享匿名桶。两处 `server.forward-headers-strategy` 都设为 `none`。参照 [RFC 7239 $8.1](https://www.rfc-editor.org/rfc/rfc7239#section-8.1) 的转发链信任边界。

| 路由            | 每秒补充 | 突发容量 | 每副本在途上限 |
|---------------|-----:|-----:|--------:|
| lucidx-bff    |  100 |  200 |     128 |
| lucidx-auth   |   20 |   40 |      32 |
| lucidx-system |  100 |  200 |     128 |

限额来自 [Gateway 路由配置](../../lucidx-deploy/nacos/config/lucidx-gateway.yaml) 的 `lx-rate`、`lx-burst`、`lx-concurrency`。按 [Spring Cloud Gateway 过滤顺序](https://docs.spring.io/spring-cloud-gateway/reference/spring-cloud-gateway-server-webflux/global-filters.html) 在净化与灰度后执行，使用 [Redis 原子脚本](https://redis.io/docs/latest/develop/programmability/eval-intro/) 的单 key 令牌桶。超额返回 429，缺少限额、配额后端出错、黑名单读写无确认或超时返回 503，两者均附 `Retry-After: 1`。业务下游异常由原异常链处理。健康探针和本地登出控制器不经过 SCG 代理路由，登出独立检验令牌和黑名单写入结果。

## 发布顺序与回退

1. 备份旧版本的路由定义、环境变量名、密钥版本及制品摘要。先为新版本全部路由配置三项 metadata，使用独立配置分组验证。切换时不能让旧网关失去原限流配置。
2. 部署 Auth 和三个验签方，逐个验证健康、登录、权限变更、撤销和拒绝路径。Auth 客户端记录主键改用稳定 `client_id`，旧随机 UUID 记录的授权码或刷新会话可能失效，升级窗口通知用户重新登录。
3. 本阶段不修改 Flyway 迁移。回滚时成组恢复应用、Nacos 配置和兼容密钥，必要时使旧授权失效并强制重新登录。禁止回退到已泄露凭据或在生产禁用校验。
4. 每次提交运行 `python .github/scripts/check_secrets.py` 和 `python .github/scripts/check_secrets.py --staged`。扫描器只报告规则、路径与行号，覆盖工作树及暂存内容，不能替代历史审计或人工检查。既有 Git 历史可能包含早期 Maven/APISIX 示例凭据。管理员须核查使用情况，轮换所有实际使用过的值，检查访问记录并按组织流程处理历史副本。
