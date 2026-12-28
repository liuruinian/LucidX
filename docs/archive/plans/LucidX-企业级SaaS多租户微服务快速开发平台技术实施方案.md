# LucidX 企业级 SaaS 多租户微服务快速开发平台技术实施方案

## 1. 方案定位

本方案以当前 LucidX 代码和 Maven POM 为事实源，保留 COLA、租户 ROW 隔离、数据权限、字段权限、BFF 会话、审计 outbox 等已有资产，参考 BladeX 的商业平台能力边界，按照“可信内核 → 代码生成 → SaaS 公共能力 → 业务使能 → 性能可靠性 → 部署运维 → 商业交付 → 企业增强”的路径推进。

默认决策：

- 同时支持 SaaS 云部署与私有化部署。
- 工作流、报表、规则引擎作为可选模块，不进入核心内核。
- 支付、账单、计费后置为独立业务域。
- 首个商业版本只正式支持 PostgreSQL + ROW 行级隔离。
- 文件生产实现采用 S3 兼容接口，本地文件系统用于开发和测试。
- 性能数值为待标定目标，必须在建立性能基线后确认。

## 2. 当前现状基线

| 领域 | 当前事实 | 对后续实施的影响 |
|---|---|---|
| 工程规模 | 根 POM 已聚合 20 个模块，包含 8 个 Starter、4 个服务、API、公共 SPI 和测试支撑 | 以现有模块边界扩展，不重建工程 |
| 技术栈 | Java 21、Spring Boot 4.1.3、Spring Cloud 2025.1.5、Spring Cloud Alibaba 2025.1.0.0、SAS 7.1.3、MyBatis-Plus 3.5.17、Nacos 3.2.4、PostgreSQL 16、Redis Cluster | 所有新增依赖进入 `lucidx-dependencies/pom.xml`，子模块不私自锁版本 |
| 架构 | COLA 四层、Command/Query 分离、Gateway 端口、DO/Mapper/Converter、ArchUnit 守护已存在 | 生成器必须复用现有垂直切片，不发明第二套架构 |
| 多租户 | ROW 行级隔离、`tenant_id`、平台只读视图、关系表归属校验已实现 | 首版只正式支持 PostgreSQL + ROW；SCHEMA/DATASOURCE 仅保留扩展接口 |
| 权限 | 数据范围 ALL/SELF/DEPT/DEPT_TREE/CUSTOM、字段 HIDDEN/MASKED/RAW、写时展开和 sessionVersion 已实现 | 作为不可绕过的生成器默认契约 |
| 认证 | BFF + HttpOnly Cookie + CSRF，Gateway 使用 JWT；Auth 当前启动时随机生成 RSA 密钥 | 多实例生产部署前必须改为共享 JWK |
| 业务能力 | 组织、部门、岗位、用户、角色、资源、字典、产品包、API-Key、审计、OIDC 已落地 | 只做回归保护和扩展，不重写 |
| 工程门禁 | 后端单测、真实 PostgreSQL/Redis 集成、ArchUnit、JaCoCo、前端类型/lint/unit/build、A0 Gate 已存在 | 继续增强，不另起炉灶 |
| 主要缺口 | README 为空、文档漂移、Nacos group 不一致、Hikari 参数未绑定、BFF 高频浪费、网关限流身份不可信、无代码生成器、无文件/导入导出/通知、缺生产部署与恢复 Runbook | 构成本方案的主体工作 |

## 3. 目标架构与不可变约束

### 3.1 目标链路

- 浏览器 → 前端 Nginx → BFF（HttpOnly Cookie、CSRF、单飞刷新）→ Gateway（JWT 验签）→ System/业务服务。
- 开放 API 客户端 → APISIX（API-Key）→ Gateway/业务服务；APISIX 与浏览器 BFF 链路分离，不形成两套用户权限规则。
- Auth 作为统一授权服务器，多实例共享 JWK；System 和业务服务通过资源服务器 Starter 验签。
- PostgreSQL 是首版唯一正式支持数据库；Redis 承担会话、锁、黑名单、缓存和审计队列。
- Nacos 统一负责配置与发现；配置、迁移、镜像和发布制品均版本化。

### 3.2 四条硬边界

1. 租户隔离是唯一硬边界；部门、本人、自定义数据权限只能在租户内进一步收窄。
2. APISIX 开放 API 链路与浏览器 BFF 会话链路职责分离。
3. 首个商业版本只正式支持 PostgreSQL + ROW；SCHEMA/DATASOURCE 保留 SPI，不计入已支持能力。
4. 已发布迁移只追加、不改写；应用回退与数据库恢复分别设计、分别验收。

### 3.3 其他固定契约

- HTTP 响应继续使用 `R<T>`；`Long/long` 默认序列化为字符串，前端 ID、分页 total 等按 `string` 处理。
- 新服务内部接口继续使用 Feign 契约模块、内部路径和内部令牌；禁止服务间依赖实现模块。
- 新租户表默认包含 `tenant_id`、`owner_user_id`、`owner_dept_id`、`owner_org_id` 和审计字段；全局表必须进入显式审查清单。
- 不使用 `del_flag` 逻辑删除；删除按物理删除和现有审计口径执行。
- 受控 Mapper 首版只生成单表 SQL；不得生成 JOIN、CTE、UNION、子查询、UPSERT、INSERT SELECT、RETURNING 等当前 `DataScopeSqlRewriter` 不支持的语法。
- Starter 自动装配类固定位于 `com.lucidx.common.<域>.autoconfigure`，并满足默认装配、非目标环境不装配、enabled=false 不装配、自定义 Bean 覆盖四件套测试。

## 4. 范围

### 4.1 In Scope

- 工程基线、文档、配置、CI/CD、测试与发布门禁。
- Auth 多实例密钥、生产配置 fail-fast、网关可信限流、秘密扫描。
- 代码生成元数据、CLI、模板、A/B/C 文件所有权、golden 样本和漂移检测。
- 租户开通编排、文件存储、通用导入导出、站内消息与 SMTP/Webhook 通知。
- 工作流、报表、规则引擎等可选业务使能模块。
- 数据源、Redis、BFF、权限快照、OAuth2、审计、限流、可观测性优化。
- 开发/生产 Compose、Kubernetes、备份恢复、升级回退和商业发布验收。
- 商业授权、源码交付、文档、技术支持和安全响应体系。
- 后续多数据库、SCHEMA/DATASOURCE 隔离、分库分表、信创、LDAP/SAML/SCIM/MFA 等企业增强。

### 4.2 Out of Scope

- 推倒重建现有 COLA、租户、权限、审计、BFF、字典、组织用户等模块。
- 引入 JHipster、Jeecg、若依等第二套代码生成或脚手架框架。
- 将前端改回浏览器 Bearer Token。
- 修改已发布的 `V1`～`V6` Flyway 脚本。
- 在首版实现动态每租户独立数据库、自动分库分表或复杂 SQL 数据权限重写。
- 将支付、账单、计费直接塞进核心系统；如后续需要，作为独立业务域实施。
- 在没有负载、故障隔离或团队职责证据时，把每个业务域都拆成独立微服务。

## 5. 分阶段实施

### 阶段 0：基线收敛与工程治理

**目标**：让干净克隆可构建、可测试、可启动，并消除文档、配置和脚本漂移。

#### 任务

1. 重写 `README.md`，补充平台定位、模块图、前置环境、启动顺序、默认账号、测试、部署和代码生成入口。
2. 更新 `docs/DDD-COLA架构编程规范.md` 和 `lucidx-fe/PRODUCT.md`，使版本、Starter 数量、服务数量、字典状态和阶段进度与当前代码一致；更新根 `pom.xml` 的过期描述。
3. 统一四个服务的 Nacos group 默认值为 `LUCIDX`，或生产 profile 强制要求显式注入；增加配置 smoke marker，防止 Nacos 配置缺失时静默回退。
4. 修改 `lucidx-deploy/scripts/Build-LxImages.ps1`：从 PATH 或 `MAVEN_HOME` 查找 Maven，从 POM 解析版本，不硬编码机器路径和 JAR 版本。
5. 修改 `lucidx-deploy/scripts/Test-LxHealth.ps1`：端口从参数或环境变量读取；清理 `lucidx-deploy/cloud.env.example` 中环境特定地址和命名空间标识，只保留占位符。
6. 扩展 `.github/workflows/ci.yml` 路径过滤，覆盖 `lucidx-deploy/sql/**`、`lucidx-deploy/nacos/**`、`lucidx-deploy/scripts/**`、`lucidx-tooling/**` 和前端 E2E。
7. 在 `.github/scripts/check_build_policy.py` 增加 R3 检查：Starter 的外部能力依赖必须为 `optional`；增加对应 Enforcer 负向场景。
8. 增加前端夹具 E2E job 和真实栈 E2E smoke job；夹具测试与真实数据库测试分离，真实栈保持单 worker。
9. 建立 BladeX 对标清单：部署形态、数据库、租户模式、权限维度、代码生成、工作流、报表、规则、分布式事务、分库分表、可观测性、对象存储、商业交付；明确 LucidX 首版采纳与后置项。

**关键文件**：`README.md`、`docs/DDD-COLA架构编程规范.md`、`lucidx-fe/PRODUCT.md`、根 `pom.xml`、四个服务的 `application.yaml`、`lucidx-deploy/scripts/Build-LxImages.ps1`、`lucidx-deploy/scripts/Test-LxHealth.ps1`、`lucidx-deploy/cloud.env.example`、`.github/workflows/ci.yml`、`.github/scripts/check_build_policy.py`。

**验收**：干净克隆按文档可完成构建与启动；CI 基础门禁通过；Nacos group 一致；构建脚本无机器路径依赖；文档版本矩阵与 POM 一致；无真实秘密或环境特定信息进入通用模板。

### 阶段 1：生产安全可信内核

**目标**：消除多实例、生产配置和网关身份层面的阻断项，确保失败关闭。

#### 任务

1. 在 `lucidx-auth` 新增 `JwkKeySource`，开发 profile 可继续使用临时 RSA 密钥；生产 profile 必须从共享文件或密钥管理系统加载 JWK/JWK Set。
2. 签名密钥使用稳定 `kid`，支持轮换重叠期：新密钥签名，旧公钥继续保留至旧 Token 过期；重启不改变公钥。
3. 新增 `AuthProductionConfigurationValidator`，生产环境拒绝开发默认客户端密钥、HTTP issuer/redirect、未显式启用的 password grant 和缺失 JWK。
4. 为 System、Gateway、Auth 增加生产配置校验器；生产环境缺少内部令牌、BFF 客户端密钥、APISIX Admin Key、API-Key AES 主密钥或 Nacos smoke marker 时启动失败。
5. 修改 `LxTenantKeyResolver` 和 Gateway 过滤链：已认证请求从 JWT claims 获取租户/用户身份；公开路由只信任已知代理 IP；确保限流发生在身份验证之后。
6. 为所有路由定义速率、突发和并发上限；Redis 黑名单故障返回明确 503 和 `Retry-After`，不得伪装为 401，也不得无限放行。
7. 增加秘密扫描 CI；禁止提交密码、Token、私钥、SMTP 凭据和真实环境端点。
8. 增加安全负向测试：伪造 `X-Tenant-ID` 不能改变限流桶；平台全租户视图不能访问受控业务表；sessionVersion 不匹配、跨租户写入、缺失租户上下文全部失败关闭。

**关键文件**：`lucidx-services/lucidx-auth/src/main/java/com/lucidx/auth/config/LxAuthorizationServerConfiguration.java`、新增 `JwkKeySource.java`、新增生产配置校验器、`lucidx-starters/lucidx-gateway-spring-boot-starter/src/main/java/com/lucidx/common/gateway/ratelimit/LxTenantKeyResolver.java`、`lucidx-services/lucidx-gateway/src/main/java/com/lucidx/gateway/auth/RedisTokenBlacklist.java`、四个服务的 `application.yaml`、部署环境模板。

**验收**：两个 Auth 实例共享 JWK 时可交叉验签；重启后 `kid` 不变；生产缺失关键配置时启动失败；伪造租户头无效；Redis 故障返回 503；全部安全负向测试通过。

### 阶段 2：代码生成平台

**目标**：建立可复现、可审计、不会覆盖业务定制代码的纵向切片生成器。

#### 任务

1. 新增 `lucidx-tooling/lucidx-codegen` 模块，注册到根 `pom.xml` 和 BOM；使用 Java 21、Picocli、FreeMarker、Jackson，不引入 Spring Boot 运行时。
2. 定义 JSON Schema v1 清单，至少包含：目标服务/包、表名、实体名、字段与类型、租户模式、归属列、数据范围、敏感字段、审计、迁移版本、资源 ID 区间、权限动作、前端路由和组件路径。
3. 实现 `validate`、`plan`、`generate`、`check` 四个 CLI 子命令；默认 dry-run，只有显式 `--write` 才落盘；输出路径限制在仓库根内，拒绝路径穿越和符号链接逃逸。
4. 实现 A/B/C 文件所有权：
   - A 类：生成器独占的结构代码和测试，可重复生成；手工漂移由 `check` 发现，覆盖必须显式执行 `--update-generated`。
   - B 类：业务扩展点，只在首次创建，永不覆盖。
   - C 类：迁移、资源种子、根 POM/BOM、Nacos、Gateway、Compose 等人工集成文件，只在缺失时创建，永不覆盖。
5. 实现后端模板：COLA 四层、Command/Query、DTO/VO、Controller、Gateway、DO/Mapper/Converter、领域测试、Controller 授权测试和集成测试。
6. 后端模板默认接入 `@PreAuthorize`、`@Transactional`、`@Audited`、`DataScopeTable.standard(...)`、有效 `@DataScope`、字段策略和租户拦截；不生成逻辑删除，不生成复杂 SQL。
7. 实现迁移和资源种子模板：租户列、归属列、审计列、复合索引、唯一约束、菜单/按钮/API 资源；资源种子不自动给角色授权。
8. 实现前端模板：`src/api/<domain>.ts`、`src/types/<domain>.ts`、列表页、表单、过滤器、单测；统一使用 `http` 访问 `/bff/api`，ID 按字符串处理，使用 `v-perm` 和现有设计令牌。
9. 实现服务/API 脚手架模板：新 `lucidx-api/lucidx-api-<domain>` 和 `lucidx-services/lucidx-<domain>`；根 POM、BOM、Nacos、Gateway、Compose 由生成器输出集成清单，不静默修改。
10. 建立 canonical `asset` 示例、golden 文件、可复现性测试和生成代码真实编译测试；CI 增加 codegen drift job。

**关键文件**：新增 `lucidx-tooling/lucidx-codegen/**`、根 `pom.xml`、`lucidx-dependencies/pom.xml`、`docs/codegen/**`、`.github/workflows/ci.yml`、`.github/scripts/check_generated_artifacts.py`。

**验收**：一条命令可生成可编译的 COLA 后端、迁移、资源种子和前端页面；第二次生成无 diff；手工修改 A 类文件后 `check` 失败；B/C 类文件保持不变；非法清单、重复字段、迁移版本冲突、资源 ID 冲突、权限码错误全部 fail fast；生成代码通过 ArchUnit、后端集成和前端全部门禁。

### 阶段 3：SaaS 公共能力闭环

**目标**：补齐租户交付、文件、数据交换和通知能力，使平台可支撑真实 SaaS 业务。

#### 任务

1. **租户开通编排**：新增 `TenantProvisioningService`，编排现有租户、产品包、组织、管理员用户和欢迎通知；支持幂等键、失败补偿和审计。保留现有 `TenantController` 和 `TenantCommandServiceImpl`，不重写。
2. **文件存储**：新增 `lucidx-common/lucidx-storage-spi` 和 `lucidx-starters/lucidx-storage-spring-boot-starter`；提供本地和 S3 兼容 Provider。新增 `FileObject`、`FileService`、`FileController`，存储 key 由服务端生成，记录 SHA-256、MIME、大小和租户；上传、下载、删除均二次鉴权并审计。
3. **通用导入导出**：新增 `lucidx-common/lucidx-io`，支持流式 CSV/XLSX；导入执行全量校验、文件内去重、权限/租户校验、单事务写入和行级错误报告；导出复用数据权限和 `FieldGuard`，隐藏字段不输出、掩码字段只输出掩码值，并防止 CSV 公式注入。
4. **通知中心**：新增 `lucidx-notify-spi` 和 `lucidx-notify-spring-boot-starter`；实现站内消息和 SMTP/Webhook，使用独立通知 outbox、receipt、重试、退避和死信；不得复用审计 outbox 的表、Stream key 或 receipt 语义。
5. **示例业务域**：通过生成器产出可选 `lucidx-demo` 服务或 System 内示例域，覆盖 CRUD、分页、数据范围、敏感字段、导入导出和审计；示例服务默认不进入生产启动集合。
6. 所有新迁移按 `V7__tenant_provisioning.sql`、`V8__file_object.sql`、`V9__notification.sql`、`V10__demo_asset.sql` 顺序追加；如实际不需要某张表，不得复用该版本号。

**关键文件**：`lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service/impl/TenantCommandServiceImpl.java`、新增 `TenantProvisioningService`、新增 storage/io/notify 模块、`lucidx-deploy/sql/migration/V7__*.sql` 至 `V10__*.sql`、System 的 `pom.xml` 与 `application.yaml`。

**验收**：租户开通重复请求结果一致且可补偿；跨租户文件下载被拒绝且不泄露存在性；路径穿越、超限文件、非法 MIME 被拒绝；导入部分错误不落库；导出与字段权限一致；通知重试不重复发送；示例域由生成器产出并通过 E2E。

### 阶段 4：可选业务使能模块

**目标**：形成 BladeX 式能力广度，但不污染核心内核。

#### 任务

1. **工作流**：基于 Flowable 提供独立 `lucidx-workflow` 模块，支持 BPMN 设计器、审批节点、多租户隔离和审计；默认不进入核心启动集合。
2. **报表**：提供独立报表模块，支持在线设计、Excel/PDF/Word 导出；导出必须复用数据权限和字段策略。
3. **规则引擎**：提供轻量规则/表达式模块，支持节点编排和 DSL；禁止在规则中直接执行任意 SQL。
4. **集成能力**：提供 Webhook、短信、邮件、对象存储适配器、开放 API 和 API-Key 管理扩展。
5. 所有模块遵循：独立 Maven 模块、独立迁移、独立权限资源、独立开关、独立测试；不得让 System 核心依赖可选业务模块。

**验收**：各模块可独立启停、独立升级；关闭可选模块时核心平台不受影响；工作流、报表、规则、导出均通过租户和权限负向测试。

### 阶段 5：性能、弹性与可观测性

**目标**：在真实负载下保持有界资源、稳定延迟和可观测性。

#### 任务

1. 先建立性能基线：使用 k6 或 JMeter 覆盖登录、BFF 会话、列表、权限密集查询、审计突发、网关限流和大响应导出；数据集包含多租户、租户倾斜、大角色数、大资源数和深分页审计数据。
2. 修复 `SystemPersistenceConfiguration`：由统一数据源工厂绑定 URL、账号、schema、Hikari pool size、timeout、idle timeout、max lifetime；暴露 Hikari 指标，并按副本数建立数据库总连接预算。
3. 统一 Redis 配置：Auth/BFF 不再各自硬编码 Cluster；复用公共 Single/Sentinel/Cluster 配置模型，显式设置连接池、线程、超时、重试和 redirect；Cluster Lua 使用同一 hash tag。
4. 优化 BFF 会话：分离有效性检查与 `lastSeenAt` 续期，使用 Hash、Lua 或节流续期，避免每请求完整反序列化/序列化和 SET 重写。
5. 优化 BFF 代理：响应改为流式转发和背压，小型/错误响应使用有界缓冲；设置最大响应体积，正确传播状态码和 headers，客户端断开时取消下游请求。
6. 优化权限快照：`DataScopeQueryServiceImpl`、`FieldPolicyQueryServiceImpl`、`PermissionQueryServiceImpl` 使用批量查询，消除 N+1；请求内缓存策略快照，跨请求缓存键包含 `tenantId + userId + sessionVersion + permission`，权限变更主动失效，缓存故障回源且失败关闭。
7. 为 `LxDataScopeInnerInterceptor` 增加有界 SQL 结构解析缓存；只缓存规范化 SQL 结构，不缓存参数、租户条件或权限数据；保持拦截器顺序不变。
8. 优化 OAuth2 Redis 授权服务：保存/删除使用 pipeline 或 Lua，token 索引使用不可逆摘要或 HMAC；保证刷新、撤销、TTL 和 Cluster 一致性。
9. 优化审计管线：使用 Redis Streams consumer group 或带 fencing 的分布式租约；支持批量投递、JDBC batch、eventId 幂等、死信和告警；审计查询改 keyset 分页，大数据量后按月分区。
10. 为定时任务增加分布式锁或 `SKIP LOCKED`，单实例 `AtomicBoolean` 只作为本地重入保护。
11. 增加统一 Resilience4j 配置：Feign/WebClient 显式 connect/read/response timeout、连接池、熔断、bulkhead；非幂等 OAuth2 操作禁止自动重试。
12. 完善结构化日志、traceId、tenantCode、MDC 和 Micrometer 指标；生产日志使用异步有界 Appender，审计关键日志不得静默丢弃；指标标签禁止高基数用户输入。
13. 建立性能门禁：30 分钟 soak 无 OOM、无线程泄漏、无连接池持续增长；稳定后要求 p95/p99 不劣化超过 10%，错误率低于 0.1%。

**关键文件**：`SystemPersistenceConfiguration.java`、`LxRedisAutoConfiguration.java`、`AuthRedisConfiguration.java`、`BffRedisConfiguration.java`、`BffSessionService.java`、`BffProxyController.java`、`BffWebClientConfiguration.java`、`DataScopeQueryServiceImpl.java`、`FieldPolicyQueryServiceImpl.java`、`PermissionQueryServiceImpl.java`、`LxDataScopeInnerInterceptor.java`、`RedisOAuth2AuthorizationService.java`、`AuditRelay.java`、`AuditGatewayImpl.java`、`AuditBackgroundTasks.java`。

**验收**：Hikari 和 Redis 参数在实际运行中生效；权限计算 SQL 数量不随角色数增长；BFF 会话写 QPS 和 JSON CPU 明显下降；大响应堆内存有界；审计故障注入下不丢事件；多实例任务不重复执行；Prometheus 可抓取关键指标；性能基线报告归档。

### 阶段 6：交付、部署与运维产品化

**目标**：让平台可复现、可部署、可升级、可恢复。

#### 任务

1. 新增开发体验 Compose：包含 PostgreSQL、Redis、Nacos、四个服务、前端和健康检查；生产 Compose 使用外部托管数据库/Redis/Nacos，显式 Secret、卷、资源限制和重启策略。
2. 新增前端 Dockerfile 和 Nginx 配置；代理 `/bff` 与 `/api`，保持 Cookie、CSRF、CORS 和 401 刷新语义。
3. 新增 `lucidx-deploy/k8s/`：四个服务和可选示例服务的 Deployment、Service、HPA、PDB、NetworkPolicy、资源 requests/limits、startup/readiness/liveness probes、优雅停机和滚动更新。
4. HPA 最大副本数必须受数据库连接预算约束；生产环境不直接暴露 Java 服务宿主机端口，统一经 APISIX/Gateway 入口。
5. 完善 CI/CD：构建、测试、镜像扫描、SBOM、不可变镜像标签、staging 部署、smoke、人工批准、canary 和回退。
6. 增加 Nacos 配置导出/导入脚本；发布后回读比对，不以 HTTP 200 作为唯一成功标准。
7. 增加 PostgreSQL `pg_dump/pg_restore` 备份恢复脚本、Nacos 配置备份、RPO/RTO 定义和恢复演练。
8. 编写升级与回退 Runbook：Flyway 只追加；破坏性变更采用 expand/contract；明确应用回退不等于数据库回退，并设置兼容窗口。
9. 增加故障处置手册：Nacos、DB、Redis、认证、BFF、数据权限拒绝、字段权限拒绝、审计积压和通知死信。

**关键文件**：`lucidx-deploy/docker-compose.saas.yaml`、新增开发/生产 Compose、新增 `lucidx-deploy/k8s/**`、新增前端 Docker/Nginx、`.github/workflows/**`、`lucidx-deploy/nacos/**`、新增备份恢复与升级回退脚本、`docs/ops/**`、`docs/UPGRADE.md`、`docs/ROLLBACK.md`、`docs/BACKUP_RESTORE.md`。

**验收**：干净克隆 30 分钟内完成构建启动；开发体验包一键启动；生产模板无默认 Secret；K8s 滚动更新和单 Pod 故障满足 PDB；HPA 不突破连接预算；备份可在全新 PostgreSQL 恢复；应用回退和配置恢复演练成功。

### 阶段 7：商业源码平台交付与授权体系

**目标**：让平台从“项目源码”变成“可商业交付的源码产品”。

#### 任务

1. 建立版本号和发布分支策略，明确 major/minor/patch 兼容范围。
2. 建立发布制品：源码包、镜像、镜像 digest、checksum、SBOM、迁移清单、配置模板版本和发布说明。
3. 建立许可证和授权交付：源码许可、商业授权书、发票、升级权益和技术支持边界。
4. 建立文档体系：README、架构规范、代码生成、部署、运维、升级、回退、备份恢复、FAQ 和最佳实践。
5. 建立安全响应流程：漏洞报告渠道、分级、修复 SLA、安全公告和补丁发布。
6. 建立依赖治理：BOM 统一版本、Enforcer、依赖漏洞扫描、许可证扫描和供应链审计。
7. 明确源码交付原则：无隐藏遥测、无后门、无不透明运行时、无未披露外部调用；客户可独立构建和部署。

**验收**：非原作者可依据文档完成构建、部署、升级和恢复；发布制品可追溯；许可证和支持边界清晰；无严重依赖漏洞和秘密泄露。

### 阶段 8：企业增强路线

**目标**：在不破坏首版契约的前提下扩展企业能力。

#### 任务

1. 基于现有 `IsolationStrategy`/`TenantDescriptor` SPI 实现 SCHEMA、DATASOURCE 隔离，使用 feature flag，单独发布，不改变 ROW 默认语义。
2. 增加 MySQL、Oracle、SQL Server、达梦、金仓等数据库适配；每新增数据库单独建立迁移、测试和兼容矩阵。
3. 根据实测数据评估只读副本、分区、分库分表；没有指标证据不实施分片。
4. 增加 LDAP、SAML、SCIM、MFA、租户级 IdP 等企业身份能力。
5. 增加 SM2/SM3/SM4、等保、信创 OS/JDK/数据库适配。
6. 如需账单、计量、支付，建立独立业务域和独立服务，不写入 System 核心模块。
7. 在 Cloud 形态稳定后，评估 Boot 单体交付形态，实现同一业务代码的单体/微服务切换。

**验收**：每项增强单独 ADR、单独测试矩阵、单独发布；不得通过弱化租户、权限或迁移约束换取企业功能。

### 阶段 9：真实试点与商业发布验收

**目标**：以可审计证据决定是否发布首个商业版本。

#### 任务

1. 选择 2～3 个真实客户或内部业务系统进行试点，覆盖租户开通、用户权限、业务生成、文件、导入导出、通知、审计和部署升级。
2. 执行完整测试矩阵：后端单测、真实 PostgreSQL/Redis 集成、ArchUnit、JaCoCo、前端类型/lint/unit/format/build、Playwright 夹具 E2E、真实栈 E2E、codegen drift、Flyway 全新库和升级库、安全负向测试、性能 soak、备份恢复演练。
3. 执行安全评审：租户隔离、数据权限、字段保护、BFF/CSRF、内部令牌、API-Key、秘密管理、依赖漏洞和日志脱敏；严重问题一票否决。
4. 建立商业级 Go/No-Go 标准：干净克隆 30 分钟启动、Auth 多实例验签、租户隔离自动证明、新业务域一键生成、第二次生成无 diff、迁移和恢复通过、K8s 滚动更新通过、无严重漏洞、制品可追溯。
5. 归档命令、退出码、测试报告、性能报告、恢复报告和制品摘要；未在当前环境重新执行证据的测试不得标记为通过。

**验收**：所有必需 job 通过，无 skipped 集成测试；至少完成一个真实客户试点；发布制品包含版本、commit、镜像 digest、checksum、SBOM；首个商业版本明确只声明 PostgreSQL + ROW。

## 6. 依赖关系与关键路径

```text
阶段 0 基线收敛
  ├─→ 阶段 1 生产安全
  │      └─→ 阶段 2 代码生成器
  │             └─→ 阶段 3 SaaS 公共能力
  │                    └─→ 阶段 4 可选业务使能
  ├─→ 阶段 5.0 性能基线（可与阶段 1 并行）
  └─→ 阶段 6 文档/部署骨架设计（可与阶段 2～4 并行）

阶段 1 + 阶段 3 + 阶段 4 + 阶段 5 → 阶段 6 完整交付与运维
阶段 6 → 阶段 7 商业交付体系
阶段 7 → 阶段 9 真实试点与商业发布
阶段 9 → 阶段 8 企业增强
```

关键路径：**阶段 0 → 阶段 1 → 阶段 2 → 阶段 3 → 阶段 5 → 阶段 6 → 阶段 7 → 阶段 9**。阶段 4 的可选模块可并行推进，但不阻塞核心商业版发布；阶段 8 仅在首个商业版发布后启动。

## 7. 测试与验收命令

### 后端基线

```text
mvn -B -ntp -Punit-tests clean install
mvn -B -ntp clean verify -Dlucidx.testcontainers=true
python .github/scripts/check_test_reports.py --mode integration --coverage --base <BASE_SHA>
python .github/scripts/check_build_policy.py --exercise-enforcer
```

### 前端基线

```text
npm ci
npm run type-check
npm run lint
npm run test:unit
npm run format:check
npm run build
npm run test:e2e
```

### 代码生成器

```text
mvn -pl lucidx-tooling/lucidx-codegen -am package
java -jar lucidx-tooling/lucidx-codegen/target/lucidx-codegen.jar validate --spec <manifest>
java -jar lucidx-tooling/lucidx-codegen/target/lucidx-codegen.jar plan --spec <manifest>
java -jar lucidx-tooling/lucidx-codegen/target/lucidx-codegen.jar generate --spec <manifest> --write
java -jar lucidx-tooling/lucidx-codegen/target/lucidx-codegen.jar check --spec <manifest>
```

## 8. 主要风险与缓解

| 风险 | 影响 | 缓解 |
|---|---|---|
| 文档与代码继续漂移 | 执行模型按错误基线实现 | 代码/POM 为事实源；阶段 0 同步文档；CI 检查版本和模块清单 |
| 生成器覆盖业务代码 | 静默丢失定制逻辑 | A/B/C 所有权、默认 dry-run、显式更新 A 类、CI drift |
| 新表或新接口绕过租户/权限 | 数据泄露 | 生成器默认租户、数据范围、字段策略、审计；负向测试 |
| 权限缓存导致撤销延迟 | 短时间越权 | 缓存键包含 sessionVersion；变更主动失效；缓存故障回源失败关闭 |
| Auth 多实例验签失败 | 随机 401、无法水平扩展 | 共享 JWK、稳定 kid、轮换重叠期、双实例交叉验签测试 |
| Nacos group 分裂 | 部分服务读不到配置 | 统一默认值；生产校验 smoke marker；配置链路测试 |
| Redis Cluster Lua 跨 slot | 原子性失效 | 统一 hash tag；Cluster 环境强制集成测试；禁止跨 slot 原子假设 |
| BFF 流式改造回归 | headers、SSE、错误响应异常 | 有界缓冲、完整背压、客户端中断和流式响应测试 |
| 审计重复或丢失 | 合规风险 | consumer group/分布式租约；receipt 幂等；至少一次语义；死信与告警 |
| HPA 扩到数据库连接耗尽 | 级联故障 | 连接预算反推 maxReplicas；设置 HPA 上限；监控 DB 活跃/等待连接 |
| 修改旧迁移 | 升级 checksum 失败、生产不可升级 | V1～V6 不可修改；新增 V7+；升级库验证 |
| E2E 不稳定 | 阻塞合并、诱导绕过门禁 | 夹具 E2E 与真实栈 E2E 分离；单 worker；失败证据保留 |
| 过早微服务化 | 运维复杂度失控 | 以负载、故障隔离、团队职责为拆分门槛 |
| 可选模块污染核心 | 核心平台不稳定 | 独立 Maven 模块、独立迁移、独立开关、独立测试 |
| 新增依赖供应链风险 | 漏洞或许可证冲突 | BOM 统一版本、Enforcer、依赖扫描、SBOM |
| 商业授权不清晰 | 交付和收入风险 | 许可证、授权书、升级权益和支持边界提前定义 |

## 9. 未采用的替代方案

1. **推倒重建或引入 JHipster/若依等框架**：现有 COLA、租户、权限、审计和 BFF 已形成资产，重建成本和高回归风险不合理。
2. **每个业务域立即拆独立微服务**：当前四服务边界足够，过早拆分会增加分布式事务、部署和排障成本。
3. **首版支持 SCHEMA/DATASOURCE 每租户独立库**：与已确认的首版 PostgreSQL + ROW 边界冲突，保留 SPI 即可。
4. **前端改回 Bearer Token**：会削弱现有 BFF、HttpOnly Cookie、CSRF 和单飞刷新安全模型。
5. **生成器直接覆盖所有文件**：不可接受；必须采用 A/B/C 所有权和漂移检测。
6. **同步扩大 `DataScopeSqlRewriter` 的 SQL 支持范围**：复杂 JOIN/CTE/子查询会显著增加越权证明难度，首版明确拒绝。
7. **先做大规模性能优化再补功能**：没有基线和真实负载时容易优化错方向；先建可见性，再处理已验证热点。
8. **修改旧 Flyway 脚本**：破坏升级 checksum 和可回退性，必须只追加。
9. **一次性复制 BladeX 的全部模块**：会显著增加交付和维护成本；应参考其能力边界，但按 LucidX 的定位分阶段实现。

## 10. 交给执行模型的固定规则

1. 按阶段顺序执行，每个阶段形成独立提交或 PR；不得跨阶段混合无关重构。
2. 每阶段开始前先运行基线测试并记录结果；没有绿色基线不得进入实现。
3. 代码/POM/测试是事实源；发现文档漂移时同 PR 修正文档。
4. 新迁移只追加；新租户表必须包含 `tenant_id`，全局表必须说明原因并加入审查清单。
5. 新接口必须声明权限、审计、租户、数据范围和字段策略中的适用项；禁止只做前端权限。
6. 新前端页面必须复用 `lucidx-fe/src/api/http.ts`、BFF Cookie、CSRF 和字符串 ID 契约。
7. 新增依赖统一进入 `lucidx-dependencies/pom.xml`；Starter 外部依赖必须 `optional`，自动装配类位于规定包。
8. 不得通过跳过测试、关闭门禁、放宽租户/权限校验来让构建通过。
9. 高风险改造使用 feature flag、灰度或可选 profile；必须提供回退步骤。
10. 每阶段交付必须包含：变更文件、测试命令与结果、迁移影响、配置影响、回退方案和已知限制。
11. 遇到计划与代码冲突时，先报告冲突和证据，再提出最小修正；不得静默改变已确认边界。
12. 未在当前环境重新执行证据的测试不得标记为通过。

## 11. 商业级 Go/No-Go 清单

- [ ] 干净克隆 30 分钟内可构建、启动、登录。
- [ ] 两个 Auth 实例可共享验签，重启后 Token 仍有效。
- [ ] 租户隔离有自动负向测试。
- [ ] 数据权限和字段权限无法被导出、文件、缓存绕过。
- [ ] 新业务域可以通过代码生成器一键生成。
- [ ] 第二次生成无 diff，手工修改会被 CI 发现。
- [ ] PostgreSQL 全新库和升级库迁移均通过。
- [ ] 备份可在全新环境恢复。
- [ ] 应用回退和数据库兼容窗口有文档和演练。
- [ ] Kubernetes 滚动更新无失败请求。
- [ ] HPA 不会打爆数据库连接。
- [ ] 审计故障注入下不丢事件。
- [ ] BFF 大响应堆内存有界。
- [ ] 无严重依赖漏洞和秘密泄露。
- [ ] 发布制品包含版本、commit、镜像 digest、checksum、SBOM。
- [ ] 至少完成一个真实客户试点。

## 12. 默认假设

- 首个商业版本同时提供开发 Compose 和生产 Compose/Kubernetes 部署路径。
- 文件生产实现采用 S3 兼容接口，本地文件系统用于开发和测试。
- 工作流、报表、规则引擎作为可选模块，不阻塞核心平台发布。
- 支付、账单、计费不属于首个核心框架版本；如后续需要，作为独立业务域实施。
- 性能数值是待标定目标，不是当前实测结论；必须在建立性能基线后确认。
