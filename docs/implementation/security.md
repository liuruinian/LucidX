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

## 阶段 A：用户级撤销、资源版本与文件事务边界

1. 新版本 System 启动前必须由 Flyway 应用 `V16__user_session_resource_revision.sql` 和 `V17__file_cleanup_claim_lease.sql`。迁移为只追加版本，V16 新增 `lx_sys_user.user_session_version`、`lx_sys_resource.revision`、用户表策略刷新触发器和活跃可见菜单路由唯一索引；V17 为文件清理意图增加类型、租约和领取令牌。历史数据存在重复路由时迁移会明确失败，必须先人工合并；禁止删除索引或改写迁移来绕过。
2. Auth 签发的 JWT 增加 `uv` 声明。System 同时校验租户 `tsv` 和用户 `uv`；缺少 `uv` 按 0 处理以兼容滚动升级窗口。重置密码、停用启用、替换角色和替换组织岗位只递增目标用户的 `user_session_version`，只撤销该用户已有令牌，不再使同租户其他用户掉线。租户级权限池、资源或套餐变化仍通过 `tsv` 执行广泛撤销。
3. ORM 拒绝显式插入与当前可信租户不一致的 `tenant_id`。参数化显式租户值无法在解析阶段证明相等时失败关闭；租户业务写入应省略 `tenant_id`，由拦截器补全。`@TenantIgnore` 的全局语句保持原有豁免语义。
4. 资源更新和删除必须携带读取时的 `expectedRevision`，缺失或非法版本返回参数错误，版本过期返回冲突；客户端重新加载后再提交，禁止静默覆盖。可见 `MENU` 必须同时配置站内路由和 `views` 下相对组件路径；活跃可见菜单路由在大小写和尾部斜杠归一化后唯一。子节点创建以及角色、租户权限池、产品包引用写入都与资源删除使用同一资源行锁协议，避免并发悬空引用。
5. 文件上传先在独立短事务登记 `UPLOAD` 清理意图并启动租约心跳，再在数据库事务外写入对象存储，最后在短事务内撤销清理意图、写入元数据并写审计。对象写入、元数据或审计失败都会保留或重建可重试清理意图。下载先在短事务读取元数据，在事务外读取并校验对象，再用短事务写下载审计；授权、存储和完整性失败写独立失败审计。删除仍只在同一事务内删除元数据并登记清理任务，不执行远程 I/O。
6. 清理 worker 先用短事务领取意图并设置租约，再在事务外删除对象，最后用短事务按领取令牌完成任务或记录重试；令牌不匹配时不会覆盖新的补偿意图。上传编排和下载编排使用 `NOT_SUPPORTED`，即使调用方已有事务也会挂起，确保对象存储 I/O 不占用数据库事务。
7. 升级顺序为：应用 V16/V17 → 部署 Auth 与 System → 部署前端 → 验证登录、单用户撤销、资源冲突和文件失败补偿。混跑期间旧 Auth 令牌没有 `uv`，新 System 按 0 处理；已有用户版本大于 0 时会要求重新登录。回退时保留 V16/V17 列、触发器、索引和清理状态，按应用组回退 Auth/System/前端，并让受影响用户重新登录。禁止回退到已泄露凭据或在生产禁用校验。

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

## 阶段 5 的会话及授权切换

Auth、BFF 和管理端须在同一切换窗口上线。首次启用 V2 会使旧 Cookie 和刷新凭据失效。发布公告应提示用户保存表单并重新登录。后续同版本滚动更新继续共享同一组 Redis 数据与签名公钥。

1. 保存旧配置和制品的摘要，核对 Redis AOF、恢复时间点、主机时钟、ACL、TLS 和访问日志。限制对键名、快照及慢日志的读取，旧版 `lucidx:oauth2:token:` 索引的键名可能含原始令牌。禁止打印键名或复制完整生产数据到测试环境。
2. 暂停签发与刷新，排空旧实例。为旧版与新版使用隔离的授权与会话命名空间。旧版 `lucidx:bff:session:` 前缀包含新版前缀，切勿按前缀批量删除，禁止 `FLUSHDB`。已签发的 JWT 可能在到期前有效。若要立即撤销，执行受支持的撤销与会话版本失效流程，保留共享黑名单，并核查各验签方的行为。
3. 先切换 Auth 和 BFF，再切换管理端。按 [RFC 9700 刷新令牌保护](https://www.rfc-editor.org/rfc/rfc9700.html#section-4.14)，刷新令牌轮换后拒绝旧凭据。授权记录和摘要索引在 `{authorization:v2}` 槽内用 Lua 和修订号更新。每项索引按令牌到期时间失效。单槽会集中负载，扩容前须按槽观察请求耗时和内存。摘要只能降低索引泄露风险，记录值与会话本身仍含敏感信息。
4. BFF 用 Redis 时间检查空闲期与绝对期限。默认每 30 秒最多更新一次访问时间，间隔同时受空闲期十分之一限制，因此实际空闲期可能提前一个续期间隔结束。轮换后仅容许上一标识在 30 秒内定位新会话，旧 CSRF 不能写入。登出删除新旧标识。反向代理须保留 `Set-Cookie`、`X-Lx-Session-Rotated` 和 `X-Lx-Session-Expired`，禁止缓存会话及业务响应。管理端收到轮换信号后合并并发的会话读取。
5. 切换后检查授权码重放、刷新令牌重放、CSRF、跨租户拒绝、登出、审计和故障恢复。异常时排空新版并恢复整组旧应用与配置，隔离仍可被旧版识别的过期授权快照，重新登录。禁止让用户重新获得已撤销会话。数据库仅前向迁移，应用回退不撤销 V11 至 V14。

公网 BFF 重启追踪，删除外来的 `traceparent`、`tracestate` 和 `baggage`。网关继续丢弃传入的内部标记头，只从服务器请求属性重建追踪头。仅在入口代理清除外部追踪头且网关仅接受可信应用流量时，才可设 `GATEWAY_ACCEPT_TRACEPARENT=true` 延续 [W3C 00 版追踪上下文](https://www.w3.org/TR/trace-context/)。链路 ID 仅供排障，不能标识用户。租户码只取已验证 JWT 或受保护会话。异步日志只在写日志的同步区间设置 MDC，跨线程请求关联通过 [Reactor Context](https://projectreactor.io/docs/core/release/reference/advancedFeatures/context.html) 传递。浏览器提供的租户头不构成可信身份。

### 登录回调与网络预算

- 登录事务按 `lucidx:bff:login:v2:form:` 和 `lucidx:bff:login:v2:oidc:` 分开保存，只把浏览器凭据或 state 的 SHA-256 摘要放入键名。切换前暂停新登录，按旧配置的事务 TTL 排空回调。未完成的登录从入口重试，禁止把旧凭据或数据库快照打印到验收记录中。
- 会话续期与凭据轮换使用同一组 Redis hash tag。受保护的非安全方法仍检查 CSRF。收到 `X-Lx-Session-Rotated: true` 后前端合并并发会话刷新，旧别名只用于过渡。变更期间不得让代理缓存会话、覆盖旋转头、合并 Set-Cookie 或重试带副作用的请求。
- `LX_HTTP_TOTAL_TIMEOUT_MS` 默认 15000，流式链路 `LX_HTTP_STREAM_TOTAL_TIMEOUT_MS` 默认 120000。到达总时限时取消整个下游请求，包括已收到响应头但正文停滞的情况。返回头已经提交时中断流，调用方须按下载结果判断完整性。入口代理空闲时限应覆盖允许的分块间隔。

## API-Key 同步与故障恢复

仅配置固定的管理面和数据面端点。生产环境的 `APISIX_ADMIN_URL`、`APISIX_GATEWAY_URL` 均要求 HTTPS。信任库需包含正确 CA。管理面只允许 System 的受控出口，禁止把密钥写入 URL。数据面调试只能使用相对路径，向目标传递 Date 和 Signature 认证头，返回最多 64 KiB 内容和少量公开响应头。保持调试权限单独授权。

1. 在停止 API-Key 写入、旧对账实例停止后追加 V15。核对旧绑定的密文与主密钥版本，避免在投递期间更换主密钥。用户提交的变更、审计发件箱与待执行操作先在本地事务提交，提交后投递。审计中的变更成功表示本地意图已持久化，须另看 `sync_status` 确认远端结果。
2. 管理写入有 8 个并发名额，调试有 4 个。连接超时 3 秒，单次 HTTP 调用限时 10 秒，拒绝重定向。只有幂等删除和停用可接受资源不存在。管理面清理前要求每页数量、总数和 ID 完整且唯一，托管标签和 `lucidx_` 前缀对应。每页最多 500 条，单页 4 MiB，总量上限 50,000 条。协议参考 [APISIX Admin API](https://apisix.apache.org/docs/apisix/admin-api/)、[HMAC 认证](https://apisix.apache.org/docs/apisix/plugins/hmac-auth/) 与 [ACL](https://apisix.apache.org/docs/apisix/plugins/acl/)。
3. 新建预检失败不写入绑定。已提交的凭证意图以加密副本重放。为防止旧密钥继承权限，远程轮换先清空路由授权，写入凭证后再发布有效标签。只有同步确认后才返回一次明文。若响应丢失或写入失败，先查现有记录和同步状态，成功对账后再次轮换获取新密钥。禁止从日志、备份或数据库解密导出凭据给用户。
4. 删除先停用本地绑定，再删除远端凭证与消费者，成功后才清理本地关系。远端不可用时，旧的 APISIX 配置可能继续生效。紧急撤权时由管理员先在上游禁用对应路由或阻断数据面访问，验证旧凭证被拒后才能解除。扩展接口还会实时检查绑定、用户、租户、版本和同步状态。
5. 关注 `lucidx_apisix_admin_permits`、`lucidx_apisix_debug_permits`、`lucidx_apisix_workers` 和 `lucidx_apisix_queue`。默认每 60 秒尝试领取到期记录，每批最多 100 条，连接故障和积压会延长实际恢复时间。90 秒的租约使用 PostgreSQL 时间，接管时沿用原操作。每个远程步骤前检查所有权，过期任务无法覆盖数据库结果。APISIX 无数据库级栅栏，超长暂停或网络分区后必须再次核对远端实际值。
6. 正常降级前先清空失败、未确认和活动租约。旧版不能解释待删除或待写凭证的状态，禁止混跑旧对账器。保留新增列及迁移历史。若有遗留操作，先隔离流量，使用同版修复程序完成对账。只记录汇总数据。

```sql
SELECT sync_action, sync_status, count(*) AS bindings,
       count(*) FILTER (WHERE sync_until > statement_timestamp()) AS leased,
       count(*) FILTER (WHERE sync_dirty) AS changed_during_delivery
FROM apisix_ak_custom_binds
GROUP BY sync_action, sync_status
ORDER BY sync_action, sync_status;
```
