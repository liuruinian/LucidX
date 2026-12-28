# LucidX 后端 DDD / COLA 架构编程规范

> 适用范围：LucidX 仓库全部后端 Java 模块（`lucidx-common`、`lucidx-api`、`lucidx-starters`、`lucidx-services`、`lucidx-tooling`），以及配套的 SQL、配置、前端速查约定。
> 事实来源为根聚合 POM、父 POM、BOM、服务配置与自动化测试。实施进度见 [执行记录](implementation/README.md)。
> JDK 21 / Maven ≥ 3.8.2 / Spring Boot 4.1.3 / Spring Cloud 2025.1.5 / Spring Cloud Alibaba 2025.1.0.0 / SAS 7.1.3 / Nacos 3.2.4 / PostgreSQL 16 / Redis Cluster / MyBatis-Plus 3.5.17 / Vue 3 + Vite 8。

---

## 1. 文档定位与架构原则

LucidX 是**企业级 SaaS 多租户微服务快速开发平台**。默认聚合 35 个模块，包含 11 个 Starter 和 4 个服务。已具备组织、用户、角色、资源、字典、产品包、API-Key、OIDC、数据与字段权限、审计、BFF 及 A0 CI 门禁。首版支持 PostgreSQL + ROW。

所有代码变更遵循以下原则：

1. **架构约束优先用构建固化**：Maven Enforcer 拦依赖违规，ArchUnit 拦分层与租户违规，ESLint boundaries 拦前端越层；不依赖 Code Review 人品。
2. **租户与权限是平台核心资产**：默认行级隔离 + SPI 预留 Schema/DB 隔离；JWT 内嵌权限，`session_version` 作为权限变更立即生效的唯一手段；角色授权写时展开，不静默扩权。
3. **显式优于隐式，失败关闭优于兜底放行**：缺少租户上下文、内部令牌、API-Key 主密钥、远程契约兜底时一律拒绝或报错，不返回 `null` / 空对象 / 空权限集合。
4. **领域模型不依赖框架**：不可变聚合与纯函数领域服务是唯一值得写纯单元测试的地方。
5. **配置分层**：结构性策略（安全放行清单、租户忽略表）留在仓库 `application.yaml`；环境相关配置与凭据只在 Nacos + 环境变量。
6. **规范随代码演进**：新增架构约束时，同步补测试或构建规则，并更新本文档。

---

## 2. 工程与模块拓扑

### 2.1 聚合工程与模块依赖 DAG

```text
LucidX/
├── lucidx-parent/                        父 POM：JDK 21、插件、Enforcer、私仓
├── lucidx-dependencies/                  BOM：唯一版本锁定点
├── lucidx-common/
│   ├── lucidx-core/                      R / ErrorCode / ServiceException / 常量 / 雪花 ID / TraceContext
│   ├── lucidx-dto/                       PageQuery / PageResult / BaseCmd / BaseVO
│   ├── lucidx-identity-spi/              租户 IdP / MFA / SCIM / LDAP / SAML 纯 Java 契约
│   ├── lucidx-metering-spi/              用量 / 配额 / 账单只读纯 Java 契约
│   ├── lucidx-permission-spi/            数据范围与字段策略
│   ├── lucidx-audit-spi/                 审计事件与发布契约
│   ├── lucidx-storage-spi/               文件存储契约
│   ├── lucidx-notify-spi/                通知与投递契约
│   ├── lucidx-io/                        CSV 和 XLSX 行级读写
│   └── lucidx-tenant-spi/                LxTenant / TenantContextHolder / @TenantIgnore / IsolationStrategy / IsolationStrategyRegistry
├── lucidx-api/
│   └── lucidx-api-system/                Feign 契约 + 快照 DTO + 失败关闭兜底（不含实现）
├── lucidx-tooling/
│   ├── lucidx-codegen/                   JSON 清单代码生成命令行
│   ├── lucidx-config-toolkit/            离线环境变量生成、校验与配置说明
│   └── lucidx-test-support/              Testcontainers 基类 / 租户隔离三断言 / ArchUnit 规则 / 一致性校验
├── lucidx-starters/
│   ├── lucidx-web-spring-boot-starter/               统一异常 / traceId / XSS / Jackson / 校验分组
│   ├── lucidx-datascope-spring-boot-starter/         数据权限 SQL 重写 / 字段访问控制
│   ├── lucidx-audit-spring-boot-starter/             审计切面 / 事件投递
│   ├── lucidx-storage-spring-boot-starter/           本地与 S3 兼容存储
│   ├── lucidx-notify-spring-boot-starter/            站内信、SMTP 与 Webhook
│   ├── lucidx-orm-spring-boot-starter/               租户行级拦截 / @TenantIgnore / 审计填充 / 分页
│   ├── lucidx-resource-server-spring-boot-starter/   JWT 权限映射 / 租户上下文 / 401·403 JSON
│   ├── lucidx-redis-spring-boot-starter/             租户 Key 前缀 / JSON 序列化 / 分布式锁
│   ├── lucidx-resilience-spring-boot-starter/        下游连接池、超时、并发隔离与熔断
│   ├── lucidx-logging-spring-boot-starter/           MDC traceId·tenantCode / 结构化日志 / Logbook
│   └── lucidx-gateway-spring-boot-starter/           按租户限流 / 伪造头剥离 / 灰度标记
├── lucidx-services/
│   ├── lucidx-gateway/                   :8080  统一入口、JWT 验签、黑名单、限流
│   ├── lucidx-auth/                      :8081  SAS 7.1.3 签发 JWT / Redis 授权存储
│   ├── lucidx-system/                    :8082  COLA 四层业务服务 + Flyway 启动迁移
│   └── lucidx-bff/                       :8083  HttpOnly 会话 / CSRF / 刷新与代理
├── lucidx-fe/                            Vue 3.5 + Vite 8 + TS 6 + Reka UI + TanStack Table
└── lucidx-deploy/                        SQL 唯一事实源 / Nacos 配置模板 / 脚本 / 容器编排
```

依赖方向：`common` 与 `api` 位于底层；`starters` 只依赖 `common`（以及第三方能力）；`services` 依赖 `common`、`starters`、`api-*`；`services` 之间禁止编译期依赖。前端与部署目录不参与 Maven 模块构建。

### 2.2 六条硬规则（R1~R6）

| #  | 规则                                                                      | 约束的问题                                    | 当前落地方式                                                                             |
|----|-------------------------------------------------------------------------|------------------------------------------|------------------------------------------------------------------------------------|
| R1 | `lucidx-common/*` 不得依赖任何 starter                                        | 循环依赖、无法被生成器/SDK 复用                       | 各 common 模块 POM 的 `bannedDependencies`                                             |
| R2 | `starter` 之间禁止相互依赖                                                      | 一个 starter 拖入半个平台                        | 各 starter POM 的 `enforce-starter-isolation`                                        |
| R3 | starter 引入其他能力依赖必须 `<optional>true</optional>`，由调用方显式声明                 | 传递依赖污染                                   | check_build_policy.py + Maven 消费方负向场景                                                                |
| R4 | `services` 之间禁止编译期依赖，只准依赖 `lucidx-api-*`                                | 服务无法独立部署                                 | 服务 POM 的 `enforce-services-independent`；`lucidx-api-system` 的 `enforce-api-purity` |
| R5 | 只有 `lucidx-services/*` 含 `@SpringBootApplication`，且该模块不可被依赖             | `Unable to find main class` / fat-jar 嵌套 | check_build_policy.py                                                                |
| R6 | `lucidx-common/core` 不得依赖 Spring Web / MyBatis / Redisson / Servlet 等框架 | 生成器、SDK、批处理无法复用                          | POM `bannedDependencies` + ArchUnit `COMMON_MUST_STAY_FRAMEWORK_FREE`              |

所有子模块共享 `lucidx-parent`，依赖版本只在 `lucidx-dependencies` 声明；`banDuplicatePomDependencyVersions` 检查重复依赖声明。Starter 自有能力坐标见 `OWN_CAPABILITIES`，新增第三方运行时依赖默认 optional，test/provided 不向消费者传递。JDK 必须为 21（`requireJavaVersion [21,22)`），Maven ≥ 3.8.2。运行凭据从部署环境注入，POM、YAML 与脚本中不留明文。

### 2.3 命名与端口约定

| 维度         | 约定                                                                    | 示例                                                                    |
|------------|-----------------------------------------------------------------------|-----------------------------------------------------------------------|
| groupId    | `com.lucidx`                                                          | —                                                                     |
| artifactId | `lucidx-{能力}-spring-boot-starter` / `lucidx-{服务}` / `lucidx-api-{服务}` | `lucidx-orm-spring-boot-starter`、`lucidx-system`、`lucidx-api-system`  |
| Java 包     | `com.lucidx.{模块}.{层}.{域}`；Starter 为 `com.lucidx.common.{capability}`  | `com.lucidx.system.app.service`、`com.lucidx.common.orm.autoconfigure` |
| 自动装配类      | `Lx{能力}AutoConfiguration`，必须位于 `com.lucidx.common.*.autoconfigure`    | `LxOrmAutoConfiguration`                                              |
| 数据库表       | `lx_sys_*`（系统表）；`apisix_*`（API-Key/APISIX 域）                          | `lx_sys_tenant`、`apisix_openapi_routes`                               |
| 数据库列       | `snake_case`；MyBatis-Plus 开启 `map-underscore-to-camel-case`           | `tenant_code` ↔ `tenantCode`                                          |
| 前端组件 / 令牌  | 组件 `Lx*`；原子令牌 `--p-*` → 语义令牌 `--c-*`                                  | `LxDataTable`、`--c-brand-500`                                         |
| 服务端口       | gateway `8080`、auth `8081`、system `8082`、前端开发默认 `3000`                | —                                                                     |

### 2.4 构建与编码

- 首次构建需把父 POM 与 BOM 安装到本地仓库：`mvn -N install -f lucidx-parent/pom.xml`、`mvn -N install -f lucidx-dependencies/pom.xml`。
- 全量门禁：`mvn verify`；需要 Testcontainers 真实 PostgreSQL/Redis 时：`mvn verify -Dlucidx.testcontainers=true`。
- `lucidx-parent` 统一关闭增量编译（规避 Mockito `ClassNotFoundException: List`），并配置 Surefire/Failsafe 的 `-Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8`。
- 源文件 UTF-8 无 BOM、LF 换行；`.ps1` 脚本只写 ASCII；提交前执行 `lucidx-deploy/scripts/Test-TextEncoding.ps1`。
- PowerShell 下包含逗号或点号属性的 `-D` 参数必须整体加引号，例如 `"-Dlucidx.testcontainers=true"`、`"-Dtest=ResourceServiceIntegrationTest"`；避免被 PowerShell 拆成参数数组。

---

## 3. COLA 四层与包结构

### 3.1 标准样板：`lucidx-system`

业务服务（当前为 `lucidx-system`）统一采用 COLA 四层，包根 `com.lucidx.system`：

```text
com.lucidx.system
├── LxSystemApplication.java
├── adapter                                  # 适配层：协议接入，薄壳
│   ├── web                                   # 对外 REST Controller（/system/**）
│   ├── internal                              # 内部契约实现（/internal/system/**）
│   └── package-info.java
├── app                                       # 应用层：用例编排、事务边界
│   ├── dto                                   # Cmd / PageQuery 入参
│   ├── vo                                    # VO 返回视图
│   ├── assembler                             # Entity → VO / DTO 装配
│   ├── event                                 # 应用事件（如 TenantAccessChangedEvent）
│   ├── service                               # 用例接口 + support 工具
│   │   └── impl                              # XxxCommandServiceImpl / XxxQueryServiceImpl
│   └── package-info.java
├── domain                                    # 领域层：业务核心，零框架依赖
│   ├── model
│   │   ├── entity                            # 聚合根 / 实体（不可变、充血）
│   │   └── value                             # 值对象 record
│   ├── gateway                               # 仓储 / 外部依赖出站端口
│   ├── service                               # 领域服务（如 ResourceTreeExpander）
│   └── package-info.java
└── infrastructure                            # 基础设施层：技术实现细节
    ├── dataobject                            # DO / Row
    ├── mapper                               # MyBatis-Plus Mapper
    ├── gateway/impl                          # Gateway 实现 + Converter + APISIX 客户端
    ├── config                               # 模块配置装配
    ├── security                             # 内部接口令牌过滤
    ├── typehandler                          # JsonbTypeHandler 等
    └── package-info.java
```

说明：`lucidx-auth`（`config / password / redis`）与 `lucidx-gateway`（`auth`）是认证/网关基础设施服务，按职责分包，不强行套 COLA 四层；`lucidx-system` 是业务域 COLA 样板。

### 3.2 各层职责与禁区

| 层              | 职责                                                             | 禁止事项                                                                                               |
|----------------|----------------------------------------------------------------|----------------------------------------------------------------------------------------------------|
| adapter        | 参数接收/校验、`@PreAuthorize` 权限点、调用 app 服务、包装 `R<T>` 返回；内部契约参数与路径映射 | 禁止写业务规则；禁止直接调用 Mapper/Gateway 做业务；禁止 try-catch 吞异常                                                 |
| app            | 用例编排、事务边界、DTO/VO 装配、事件发布、跨聚合协作                                 | 禁止出现 SQL/Wrapper；禁止依赖 DO/Converter；禁止把 Controller 细节带进来                                            |
| domain         | 不可变聚合与值对象、业务校验、状态转换、领域服务纯函数、Gateway 端口定义                       | 禁止 import Spring Web / Servlet / MyBatis / Redisson / infrastructure 具体实现；禁止成为纯 getter/setter 贫血对象 |
| infrastructure | Gateway 实现、DO↔Entity 转换、MyBatis/外部客户端/配置装配、租户拦截集成              | 禁止被 domain 反向依赖具体类型；禁止把 DO 暴露到 app/adapter                                                         |

### 3.3 依赖方向与 ArchUnit 守护

```text
adapter → app → domain ← infrastructure
```

- `domain` 只允许依赖 `com.lucidx.common.core`、`com.lucidx.common.tenant`（如 `IsolationMode`）与 JDK；不依赖框架。
- `infrastructure` 实现 `domain.gateway` 接口（依赖倒置），通过 Spring 注解注册为 Bean。
- 任何越层调用（Controller 直调 Mapper、app 直接使用 DO、domain import Web 类型）视为架构缺陷。

统一规则集位于 `lucidx-tooling/lucidx-test-support/.../arch/LxArchitectureRules.java`，由 `LxArchitectureRuleLibrary` 暴露，业务模块在 `SystemArchitectureTest` 中一行引入：

```java
@AnalyzeClasses(packages = "com.lucidx", importOptions = ImportOption.DoNotIncludeTests.class)
class SystemArchitectureTest {
    @ArchTest
    static final ArchTests frameworkRules = ArchTests.in(LxArchitectureRuleLibrary.class);
}
```

规则清单：

| 规则                                       | 作用                                                                                                  |
|------------------------------------------|-----------------------------------------------------------------------------------------------------|
| `LAYERING`                               | COLA 分层单向：Adapter 不可被访问；App 只允许 Adapter 访问；Domain 只允许 App/Infra 访问；Infrastructure 只允许 App/Domain 访问 |
| `CROSS_TENANT_QUERY_MUST_BE_ANNOTATED`   | Mapper 上匹配 `(listByTenant\|selectAllCrossTenant\|countCrossTenant).*` 的方法必须标注 `@TenantIgnore`       |
| `AUTOCONFIGURE_CLASSES_MUST_BE_ISOLATED` | 类名以 `AutoConfiguration` 结尾的类必须位于 `com.lucidx.common..autoconfigure`                                 |
| `COMMON_MUST_STAY_FRAMEWORK_FREE`        | `common.core/dto/tenant` 不得依赖 Spring Web/Boot、MyBatis、Redisson、Servlet                              |
| `DOMAIN_MUST_NOT_DEPEND_ON_WEB`          | `..domain..` 不得依赖 `org.springframework.web..`、`jakarta.servlet..`                                   |

接线注意：

- `@AnalyzeClasses` **不会被子类继承**；必须由各模块测试类自行声明，再通过 `ArchTests.in(LxArchitectureRuleLibrary.class)` 引入规则库，不能靠继承带 `@AnalyzeClasses` 的基类。
- 规则库字段必须 `public static`（ArchUnit 反射读取）。
- 骨架期可能没有匹配类，规则统一加 `.allowEmptyShould(true)`；一旦出现匹配类，违规仍会失败。
- 四层各自的 `package-info.java` 必须写明本层职责与依赖方向，作为文档与 ArchUnit 规则的对应说明。

---

## 4. 应用层规范

### 4.1 用例服务拆分

- 业务域的 CRUD 用例按读写拆分：`XxxCommandService` + `impl/XxxCommandServiceImpl` 负责写；`XxxQueryService` + `impl/XxxQueryServiceImpl` 负责读。接口定义在 `app.service`，实现在 `app.service.impl`。
- 跨领域编排/导入导出/外部同步可使用专门的应用服务，不强行套用 Command/Query 二元命名，例如 `DictImportService`、`ApiKeySyncService`、`OpenApiRouteService`、`PermissionQueryService`、`TenantResourceService`。
- 禁止出现包揽一切的 `XxxAppService`；一个服务只编排一类用例。判断归属：方法内只要有写操作（含关系表替换、事件发布），归 Command；纯读取、转换、计算归 Query。
- 写用例返回主键或关键结果 VO（如 `long`、`ApiKeySecretVO`）；读用例返回 `VO`、`PageResult<VO>` 或契约快照 DTO；不向 adapter 返回领域实体或 DO。

### 4.2 事务边界

- 事务只开在 `CommandServiceImpl` 的公开方法上（`@Transactional`）；`QueryServiceImpl` 可在类上使用 `@Transactional(readOnly = true)`（如 `TenantQueryServiceImpl`）。
- 领域对象只做内存校验与状态转换，不感知事务；Gateway 实现保证单次 SQL/单元操作的原子性。
- 写链路里涉及多个关系表的操作必须在同一事务内（角色授权替换、级联删除、路由授权清理等）。
- 事务内不直接做不可回滚的外部副作用；外部系统联动通过**事务提交后事件**触发（`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)`），或通过同步状态字段 + 定时对账兜底（见 `ApiKeyAccessEventListener` 与 `ApiKeySyncService`）。
- 外部调用需要尝试补偿时，在 Gateway/编排服务内处理并记录 `sync_status` / `sync_message`，不要让外部失败静默吞掉。

### 4.3 DTO / VO / Assembler 约定

| 类型      | 后缀                          | 位置                   | 说明 / 示例                                                                              |
|---------|-----------------------------|----------------------|--------------------------------------------------------------------------------------|
| 命令入参    | `Cmd`                       | `app.dto`            | `TenantCreateCmd`、`TenantUpdateCmd`、`TenantStatusCmd`、`ApiKeyAuthorizeCmd`           |
| 分页/查询入参 | `PageQuery`（继承 `PageQuery`） | `app.dto`            | `TenantPageQuery`、`DictPageQuery`、`ApiKeyPageQuery`；不要再造一套 `XxxQry`                  |
| 返回视图    | `VO`                        | `app.vo`             | `TenantVO`、`RoleDiffVO`、`ApiKeySyncResultVO`；内部契约快照放 `lucidx-api-system` 的 DTO       |
| 装配器     | `XxxAssembler`              | `app.assembler`      | 无状态静态方法：`TenantAssembler.toVO`、`RoleAssembler.toDiff`、`UserAssembler.toAuthSnapshot` |
| 领域值对象   | 无固定后缀（record）               | `domain.model.value` | `ApiKeyBindRef`、`ApisixRouteSpec`、`UpstreamNode`                                     |

规则：

- `Cmd` / `PageQuery` 是应用层入参，不得下渗到 domain 签名；domain 只接收实体、值对象或明确参数。
- DTO 使用 Lombok `@Data`；分页查询继承 `com.lucidx.common.dto.PageQuery`，需要 `@EqualsAndHashCode(callSuper = true)`。
- 分页结果统一返回 `PageResult<T>`（`records / total / pageNum / pageSize`，构造时不可变拷贝）。
- 雪花 ID 全部使用 `Long` / 前端 `string`；JSON 序列化默认把 `Long`/`long` 输出为字符串（`lucidx.web.jackson.long-as-string=true`），前端类型定义必须按 `string` 处理 ID 与 `total`。
- 金额/时间等时间字段使用 `OffsetDateTime`；响应中时间按 ISO-8601 输出（禁用时间戳数字）。

### 4.4 Controller 适配规范

- 对外 REST Controller 放 `adapter.web`，路径按域划分：`/system/tenant`、`/system/user`、`/system/role`、`/system/menu`（菜单管理，底层统一资源树）、`/system/dict`、`/system/apikey`。
- 构造器显式注入 `CommandService` / `QueryService`（如 `TenantController` 双注入），字段 `private final`；不要把 Gateway/Mapper 注入 Controller。
- 权限点统一使用 `@PreAuthorize("hasAuthority('...')")`，权限串必须与 `R__resource_seed.sql` 的 `BUTTON` / `API` 行完全一致；前端 `v-perm` 只隐藏按钮，后端 `@PreAuthorize` 是唯一安全防线。
- 入参校验使用 `@Validated`（类级 + 请求体 `@Validated @RequestBody`，GET 查询对象用 `@Valid`）；业务非法值由领域层抛 `ServiceException`，Controller 不做 try-catch 吞异常。
- 路径参数是唯一事实源：请求体里同名字段在 Controller 用路径值覆盖（如 `TenantController.changeStatus` 的 `cmd.setId(id)`），防止“路径 A、请求体 B”。
- 对外接口按 REST 语义使用 `GET`（查询）、`POST`（创建/动作）、`PUT`（更新/状态）、`DELETE`（删除）；返回值统一 `R<T>`。
- 内部契约 Controller 放 `adapter.internal`，路径前缀 `SystemApiConstants.INTERNAL_PREFIX`（`/internal/system`），实现 Feign 契约接口但**显式重复写映射注解**，便于排查 404；不加 `@PreAuthorize`，由 `InternalTokenFilter` 统一校验内部令牌。

### 4.5 幂等、事件与状态联动

- 幂等优先：目标状态与当前一致时直接返回，不重复写库、不无故递增会话版本。示例：`Tenant.changeStatus` 相同状态返回原对象；`RoleCommandServiceImpl.assignResources` 展开集合与现有集合相同时直接返回。
- 权限相关变更发布应用事件（`TenantAccessChangedEvent`、`UserAccessChangedEvent`），由 `ApiKeyAccessEventListener` 在事务提交后刷新 APISIX Consumer 标签；定时对账 `ApiKeySyncService.reconcileScheduled()` 作为兜底。
- 事件只携带最小标识（如 `userId` / `tenantId`），消费方自行重新加载当前状态，避免事件携带过期快照。

---

## 5. 领域层规范

### 5.1 不可变聚合与充血模型

- 聚合根字段全部 `final`，构造器私有；对外提供静态工厂：
    - `create(...)`：新建，执行全部业务校验与默认值；
    - `restore(...)`：从持久化重建，**不做业务校验**（避免历史脏数据一读就抛异常）；
    - 更新方法返回新实例（如 `rename`、`limit`、`changeStatus`、`updateProfile`、`bind`、`unbind`、`rotateSecret`）。
- 所有业务不变量留在实体方法内，应用层只编排“取数 → 调用实体行为 → Gateway 落库”。
- 按 id 定义值相等：`equals/hashCode` 使用 `id`（如 `Tenant`、`Role`、`Resource`），值对象使用 `record` 默认相等。

当前核心聚合与行为示例：

| 聚合                      | 关键不变量 / 行为                                                                                                       |
|-------------------------|------------------------------------------------------------------------------------------------------------------|
| `Tenant`                | 租户编码正则 `^[a-z][a-z0-9_-]{1,63}$`；平台租户不可停用/删除；`changeStatus` 仅在状态变化时 `sessionVersion + 1`；SCHEMA/DATASOURCE 必填项校验 |
| `User`                  | 用户名/昵称校验、密码哈希不可逆、状态启停、资料修改                                                                                       |
| `Role`                  | 角色编码 `^[A-Z][A-Z0-9_]{2,63}$`；受保护角色不可删除；数据范围 `ALL/SELF/DEPT/CUSTOM`                                              |
| `Resource`              | 类型 `DIR/MENU/BUTTON/API`；范围 `P/T`；API 必须带 `httpMethod + apiPattern`；编码/类型/范围/父节点创建后不可变                           |
| `DictType` / `DictItem` | `systemFlag` 内置类型不可删除、不可改编码；内置字典项不可改值、不可删除；同类型下 `value` 唯一                                                       |
| `ApiKeyBind`            | Secret 密文必须 `AK:` 前缀；`activeForAccess()` 要求启用 + 已绑定 + 有用户；Secret 只能通过 `rotateSecret` 轮换；AppKey/客户编码格式校验          |
| `OpenApiRoute`          | `routeKey`、`httpMethod`、`uri`、上游节点、ACL 开关与状态校验                                                                   |

### 5.2 何时下沉到实体 / 领域服务

满足任一条件应下沉为实体方法：

1. 同一段状态判断/流转逻辑在 ≥2 个应用服务出现；
2. 只依赖实体自身字段，不需要额外查库；
3. 涉及实体不变量（如“平台租户不允许停用”“相同状态不递增会话版本”）。

跨聚合协作或需要查库才能完成的规则放 `domain.service`，且优先做成**纯函数**。样板：`ResourceTreeExpander.expand(all, selectedIds)` 计算“自身 + 全部子孙”的写时展开闭包：

- 纯函数、无 Spring 依赖、可直接单元测试；
- 可选择不存在 ID 被忽略、保持插入顺序；
- 禁用节点仍会被展开，避免授权后菜单突然消失。

### 5.3 值对象与 Gateway 端口

- 值对象放 `domain.model.value`，统一用 `record`（`ApiKeyBindRef`、`ApisixRouteSpec`、`ApisixManagedRoute`、`UpstreamNode`、`GatewayDebugResponse`），不可变、无框架注解。
- Gateway 接口放 `domain.gateway`，命名语义化：
    - 仓储类：`TenantGateway`、`UserGateway`、`RoleGateway`、`ResourceGateway`、`TenantResourceGateway`、`DictTypeGateway`、`DictItemGateway`、`OpenApiRouteGateway`、`ApiKeyBindGateway`；
    - 外部系统端口：`ApisixAdminPort`、`ApisixGatewayPort`。
- 端口签名规则：单条查询返回 `Optional<Entity>`；列表返回 `List/Set`；分页返回 `PageResult<Entity>`；写方法使用语义名（`replaceResources`、`replaceAuthorizedRoutes`、`bumpSessionVersion`、`deleteAuthorizedRoutes`），禁止暴露 `selectList(Wrapper)` 这类 ORM 语义；禁止出现 DO、Mapper、Wrapper 类型。

### 5.4 Java 通用编码约定（强制）

- **禁止 `var`**：局部变量、`for`、`try-with-resources` 一律显式声明类型。
- **分支必须带花括号**：`if / else / for / while` 即使只有一条语句也要换行加 `{}`。
- **依赖注入**：业务类使用显式构造器 + `private final` 字段（当前 `lucidx-system` 统一风格）；不要用字段注入（`@Autowired` 字段）；DTO / DO 使用 Lombok `@Data`；领域实体不使用 Lombok。
- **日志**：统一 `private static final Logger log = LoggerFactory.getLogger(Xxx.class)`，不使用 `@Slf4j`；关键写操作打 INFO 带业务标识（如 `roleId`、`appKey`），异常按级别带堆栈；**禁止记录密码、Secret、Token、内部令牌**。
- **异常表达**：可预期业务失败抛 `ServiceException`（携带 `ErrorCode` 与用户可读中文消息）；不要返回 `null` 表示失败；不要吞异常。
- **空值处理**：入口与领域层做非空校验；使用 `Objects.requireNonNull` 或 `ServiceException.paramInvalid`；`Optional` 只用于 Gateway 查询返回值。
- **常量收口**：请求头、JWT claim、MDC key、分页上下限、平台租户编码、状态值统一放 `LxConstants`；禁止在业务代码硬编码 header/claim 字符串。
- **排版**：方法按“校验 → 取数 → 组装 → 返回”分段空行；参数超过 2 个或超行宽逐行缩进；方法链超长逐级换行；类与方法 Javadoc 说明“为什么”，不要堆砌无信息注释。

---

## 6. 基础设施与持久化规范

### 6.1 DO / Mapper / Converter / GatewayImpl

- **DO**（`infrastructure.dataobject`）：`@Data` + `@TableName("表名")` + `@TableId(type = IdType.INPUT)`（主键由应用侧 `IdGenerator.nextId()` 生成雪花 ID，不用数据库序列）；审计字段使用 `@TableField(fill = FieldFill.INSERT / INSERT_UPDATE)`。
- **字段一致性**：Entity 与 DO 同名字段类型必须完全一致（`int` ≠ `Integer`、`Long` ≠ `Integer`），由 `EntityDataObjectConsistency` 测试校验；DO 必须覆盖 Entity 全部实例字段（严格模式）。
- **Mapper**（`infrastructure.mapper`）：继承 `BaseMapper<DO>`；只做数据库访问，不写业务判断；需要跨租户读的方法必须标 `@TenantIgnore(Reason)` 并使用可被 ArchUnit 识别的方法名前缀（`listByTenant*` / `selectAllCrossTenant*` / `countCrossTenant*`）。
- **Converter**（`infrastructure.gateway.impl.XxxConverter`）：静态映射方法 `toDomain` / `toDataObject` / `toVO`（转换只发生在 infrastructure，禁止把 DO 穿透到 app/adapter/domain）。
- **GatewayImpl**：`@Component`，实现 `domain.gateway` 接口；只在这里使用 `LambdaQueryWrapper` / `LambdaUpdateWrapper` / `Page<DO>`；单条查询返回 `Optional`；分页返回 `PageResult`；更新行数为 0 时抛 `ServiceException(ErrorCode.NOT_FOUND/CONFLICT, ...)`。

持久化实现细节：

- **更新用显式 SET**：`updateById` 会忽略 `null` 字段，“清空到期时间/备注”会静默失败；统一用 `update(patch, Wrappers.<DO>lambdaUpdate().eq(id).set(...))`（如 `TenantGatewayImpl.update`）。
- **唯一性冲突翻译**：不依赖先查后写；捕获 `DuplicateKeyException` 翻译为 `ServiceException(ErrorCode.CONFLICT, ...)`，让上层错误语义稳定。
- **乐观版本**：API-Key / OpenAPI 路由使用 `id + version` 条件更新/删除，版本不匹配返回 `CONFLICT`（“已被其他操作修改，请刷新后重试”）；`version` 字段由 Gateway 显式自增。
- **大小写不敏感搜索**：PostgreSQL 的 `LIKE` 默认区分大小写，关键字搜索统一写 `lower(column) like lower({0})` 或等价 Lambda 处理（参考 `TenantGatewayImpl.page`），禁止拼接用户输入。
- **JSONB**：`ext_json`、`hosts`、`upstream_nodes` 等 JSONB 列使用 `JsonbTypeHandler`（`PGobject`），不要用 `setString` 直接写入；JSON 格式校验在领域/应用层先做。
- **租户递增**：`bumpSessionVersion` 使用数据库侧 `setSql("session_version = session_version + 1")`，避免先读后写并发丢递增。

### 6.2 租户拦截、审计填充与删除语义

`lucidx-orm-spring-boot-starter` 的 MyBatis-Plus 内拦截器顺序固定为三 步，不得调整：

```text
LxTenantIgnoreInnerInterceptor   # 先记录当前 statement 是否带 @TenantIgnore
→ TenantLineInnerInterceptor     # 再追加 tenant_id 条件 / 插入补列
→ PaginationInnerInterceptor     # 最后分页改写（否则 count(*) 绕过租户条件）
```

- `LxTenantLineHandler` 行为：
    - 没有租户上下文时**失败**（抛 `TENANT_REQUIRED`），不静默放行全表；
    - `platformWide` 只对 `SELECT` 忽略租户条件；`INSERT/UPDATE/DELETE` 仍补当前平台租户，不写出 `NULL` 或跨租户改写；
    - 表名比较前归一化（去引号、库名前缀、转小写）；
    - 显式 `@TenantIgnore` 由 `LxTenantIgnoreInnerInterceptor` 绑定 statement 后放行；`@TenantIgnore` 只豁免 SQL 拼接，不豁免鉴权；
    - 插入语句业务方已显式写 `tenant_id` 时不再覆盖。
- 当前 `ignore-tables`（不含 `tenant_id` 的全局/关系表）：`lx_sys_tenant`、`lx_sys_resource`、`lx_sys_role_resource`、`lx_sys_user_role`、`lx_sys_tenant_resource`、`lx_sys_product_package`、`lx_sys_product_package_resource`、`lx_sys_dict_type`、`lx_sys_dict_item`、`apisix_ak_custom_routes`、`apisix_openapi_routes`。
- 新增表必须二选一：带 `tenant_id`（参与行级隔离），或加入 `lucidx.tenant.ignore-tables` 并同步更新 `SystemBootstrapConfigTest`。测试基类 `AbstractPersistenceIntegrationTest` 中的 `ignore-tables` 列表也必须同步。
- 审计字段由 `LxMetaObjectHandler` 统一填充：`created_by / created_at / updated_by / updated_at`，仅在字段存在、类型匹配且当前为空时填充（不覆盖业务显式赋值）；时间来自注入的 `Clock`（便于测试固定时间），操作者来自 `LxAuditorProvider`（默认取 `actingBy`，否则 `tenantCode`）。

**物理删除（当前统一口径）**：

- 最终 schema 不含 `del_flag`，不使用 `@TableLogic`；`deleteById` 就是物理 `DELETE`。唯一索引为普通唯一索引，删除后编码/用户名/客户编码/路由标识可立即复用。
- 历史增量脚本 V1~V6 已合并为最终单基线 `V1__baseline.sql`（直接不含 `del_flag`、普通唯一索引）；共享库 SaaS 产品包与租户扩展字段以 `V2__product_package.sql` 追加。版本脚本部署后不可再改，后续变更只能追加新版本迁移。
- 删除必须清理关系/从属记录，且在同一事务内完成：
    - 用户删除 → 清理 `lx_sys_user_role`；
    - 角色删除 → 清理 `lx_sys_role_resource` 与 `lx_sys_user_role`，并递增租户 `session_version`；
    - 资源删除 → 先校验无子节点且无角色引用，再物理删除；Gateway 同步清理该资源的角色/权限池残留关系；存在子节点或角色引用时拒绝并提示；
    - API-Key 删除 → 删除 APISIX Consumer/凭证、清理 `apisix_ak_custom_routes`，再删主表；
    - OpenAPI 路由删除 → 物理删除并清理 `apisix_ak_custom_routes`；
    - 租户删除仅删租户记录（不级联删除用户/角色，保持现有边界）。

### 6.3 SQL 迁移与种子规范

SQL 唯一事实源在 `lucidx-deploy/sql`，目录按职责分层：

```text
lucidx-deploy/sql/
├── README.md
├── migration/          # V{n}__{说明}.sql：按版本顺序执行，只追加，不修改已上线内容
│   ├── V1__baseline.sql        # 最终单基线：12 张表一次建齐（历史 V2~V6 已合并舍弃）
│   └── V2__product_package.sql # 产品包/套餐资源双表 + 租户联系人/域名/package_id
├── seed/               # R__{说明}.sql：可重复执行，必须幂等（ON CONFLICT DO NOTHING 或先查后写）
│   ├── R__tenant_seed.sql      # 平台租户（id=1, platform, PLATFORM）
│   ├── R__dict_seed.sql
│   └── R__resource_seed.sql
└── dev/                # 仅开发/演示手工脚本（如 seed-platform-admin.sql），不打包进 Flyway
```

- `lucidx-system/pom.xml` 通过两个 `<resource>` 目录把 `migration/V*.sql` 与 `seed/R__*.sql` 统一复制到 `classpath:db/migration`；`dev/` 不参与打包。
- 版本脚本一旦部署禁止改内容（校验和会失败）；后续变更一律新增 `V3__...sql`。表结构/索引/约束/注释变更都在迁移中完成；测试通过 `BaselineMigrationTest`、`DictMigrationTest`、`ApiKeyMigrationTest`、`ResourceSeedTest` 验证。存量开发库合并基线后需执行 Flyway `repair` 对齐 V1 校验和，并清理历史表中废弃的旧版本行。
- 建表默认约定：主键 `BIGINT`（应用侧雪花 ID）；时间 `TIMESTAMPTZ`；状态/类型用 `VARCHAR` + CHECK 约束；统一 `COMMENT ON TABLE/COLUMN`；关系表主键明确写死（如 `(role_id, resource_id)`）；不建 `del_flag`，唯一约束用普通唯一索引。
- 种子必须可重复执行；平台管理员资源授权采用幂等 `INSERT ... SELECT ... ON CONFLICT DO NOTHING` 全量补齐（参考 `R__resource_seed.sql`），新增资源无需再逐个维护授权范围。
- 新权限点需同步三处：后端 Controller `@PreAuthorize`、`seed/R__resource_seed.sql` 的 `BUTTON`/`API` 行、前端 `v-perm`；现有资源树为 `DIR / MENU / BUTTON / API` 一棵树，`BUTTON` 与 `API` 共用同一个 `perms`。
- 迁移/种子测试与 Flyway 在真实 PostgreSQL 16 上执行，使用独立 schema（`lx_system_test`）隔离 `flyway.clean()`；Testcontainers 用例默认跳过，用 `-Dlucidx.testcontainers=true` 开启。

---

## 7. 多租户、认证与权限

### 7.1 租户身份与上下文

```java
public record LxTenant(
        Long tenantId,          // 租户主键，必填
        String tenantCode,      // 租户编码，必填；用于 MDC / Redis Key 前缀
        IsolationMode isolation,// ROW（当前实现）/ SCHEMA / DATASOURCE（预留 SPI）
        boolean platformWide,   // 平台全租户只读视图
        String actingBy,        // 超管代入时的真实操作者
        long sessionVersion     // 租户会话版本，与 JWT tsv 比对
) {}
```

| 身份模式  | 判据                                | `platformWide`          | 数据范围      |
|-------|-----------------------------------|-------------------------|-----------|
| 平台全租户 | 平台租户 + 平台管理员角色 + 未带 `X-Tenant-ID` | `true`                  | 跨租户**只读** |
| 企业自身  | 普通租户 JWT                          | `false`                 | 仅本租户      |
| 超管代入  | 平台租户 + 平台管理员角色 + `X-Tenant-ID`    | `false`，`actingBy` = 超管 | 目标企业      |

- `platformWide` 必须由「租户类型 + 角色」联合判定，不能只看角色；`LxTenant.allowsWrite()` 在平台全租户视图返回 `false`。
- `TenantContextHolder` 使用普通 `ThreadLocal`，**禁止 `InheritableThreadLocal`**（线程池复用会串租户）；异步/线程池任务必须显式用 `callWith` / `runWith` / `wrap` 传递并恢复上下文。
- `TenantContextHolder.require()` 在无上下文时抛 `TENANT_REQUIRED`；过滤器在 `finally` 中清理 ThreadLocal 与 MDC。
- 隔离模式枚举预留 `SCHEMA`/`DATASOURCE` 与 `IsolationStrategy` SPI，当前只实现 `ROW`。`TenantDescriptor` 在构造时校验模式与物理落点，`IsolationStrategyRegistry` 拒绝重复模式并对未实现模式失败关闭；ORM Starter 默认保留 ROW 策略，新增实现不改变业务调用方。阶段 D 只交付契约和注册表，不实现 schema 切换、动态数据源或按租户 DDL，详见 [ADR-0006](adr/ADR-0006-isolation-strategy-extension.md)。

### 7.2 过滤器链与安全入口

| Order  | Filter / 组件                        | 职责                                                                                           |
|--------|------------------------------------|----------------------------------------------------------------------------------------------|
| `-300` | `TraceIdFilter`                    | 生成/透传 traceId，写入 `TraceContext` 与 MDC                                                        |
| `-100` | Spring Security `FilterChainProxy` | JWT 验签、构建 `Authentication`（资源服务器 starter 提供）                                                 |
| `-95`  | `InternalTokenFilter`              | 校验 `/internal/**` 的 `X-Lx-Internal-Token`；必须在安全链之后、租户过滤器之前                                   |
| `-90`  | `TenantContextFilter`              | 从已认证 `JwtAuthenticationToken` 解析 `LxTenant`，设置 `TenantContextHolder` + MDC `tenantCode`，退出清理 |
| `-80`  | `LogbookFilter`                    | 出入参日志（此时租户已就绪，日志带 `tenantCode`）                                                              |

关键规则：

- 安全配置由 `lucidx-resource-server-spring-boot-starter` 提供：stateless；关闭 CSRF / formLogin / httpBasic / logout；**服务端不开 CORS**（唯一入口网关统一处理，重复下发 `Access-Control-*` 会导致浏览器跨域错误）。
- `LxSecurityAutoConfiguration` 必须排在 `SecurityAutoConfiguration` 之前并自带 `@EnableWebSecurity`；`requestMatchers` 使用 `PathPatternRequestMatcher`，避免无 WebMvc 环境下 `MvcRequestMatcher` 依赖缺失；`JwtAuthenticationToken` 必须使用带 authorities 的构造器。
- `lucidx.security.permit-all` 放行清单只允许内部接口、健康检查与 `/error`；清单写在仓库 `application.yaml`，不放 Nacos。
- 内部令牌比较必须常量时间（`MessageDigest.isEqual`）；**未配置令牌时拒绝一切内部调用**（失败关闭）；401 响应体是带 `traceId` 的 `R`。
- JWT claims 统一由 `LxConstants` 定义：`sub`、`tenant_id`、`tenant_code`、`isolation`、`permissions`、`roles`、`tsv`、`act_by`；权限唯一判定来源是 `permissions` → Spring Security authorities。
- 网关剥离客户端伪造的 `X-Lx-*` 头，但保留 `X-Tenant-ID`（超管代入的合法输入，由下游结合 JWT 校验）；`LxHeaderSanitizeFilter` 是最高优先级的全局过滤器之一。

### 7.3 认证服务 `lucidx-auth`

- 基于 Spring Authorization Server 7.1.3，支持密码模式（自定义 Converter/Provider）、授权码 + PKCE、客户端凭证、刷新令牌；JWT 由 `JwtGenerator` 签发并写入 `LxJwtClaimsCustomizer` 的 claims。
- 授权记录存 Redis（`RedisOAuth2AuthorizationService`），通过同槽 Lua 按版本更新记录和 SHA-256 摘要索引，令牌索引独立过期。刷新令牌单次使用，授权码交换与刷新均禁止自动重试。
- `lucidx-auth` 不引 `lucidx-resource-server-spring-boot-starter`（避免全局 JWT 安全链与 SAS 两条链冲突）；与 BFF、Gateway 共用 Redis Starter 的 Lettuce 连接配置，三个服务均排除 Redisson 客户端。
- 登录/用户/租户快照通过 `lucidx-api-system` 的 Feign 契约调用 `lucidx-system` 内部接口。

### 7.4 网关服务 `lucidx-gateway`

- Spring Cloud Gateway 响应式网关：路由配置来自 Nacos（`spring.cloud.gateway.server.webflux.routes` 等），JWT 验签 + Caffeine 本地缓存 + Redis 黑名单（`LxGatewayAuthFilter` / `LxTokenBlacklist`）。
- 复用 `lucidx-gateway-spring-boot-starter`：按租户限流 KeyResolver、`X-Lx-*` 伪造头剥离、灰度标记；该 starter 自动配置必须排在 `GatewayAutoConfiguration` 之前，避免默认 `principalNameKeyResolver` 抢先注册。
- 网关不承载业务逻辑；内网服务端口可被直连，所以内部接口仍需令牌校验。

### 7.5 权限模型：统一资源树 + 权限池 + 写时展开

- **统一资源树** `lx_sys_resource`：`DIR / MENU / BUTTON / API` 共一棵树；`scope=P` 平台专属、`scope=T` 租户可用；`BUTTON` 与 `API` 共用 `perms`，结构上避免“有按钮无接口权限”。
- **权限池** `lx_sys_tenant_resource`：企业可用资源上限，按来源分 `PACKAGE`（产品包闭包）与 `MANUAL`（手工补充），有效池为并集；平台租户不受池限制；产品包绑定/更新自动同步 `PACKAGE` 行并清理超权角色授权；池授权只允许 `T` 类资源并写时展开闭包。
- **角色授权快照**支持两种提交方式。只传 `resourceIds` 时，服务端保留写时展开自身与全部子孙的旧契约。同时传入 `expectedResourceIds` 时，服务端核对原授权，再按精确勾选保存。两条路径的预览与保存共用 `RoleGrantPolicy`，检查资源存在性、企业权限池与 2000 项上限。目标集合不变时不递增会话版本。详见[角色管理与授权校验](implementation/role-management.md)。
- **导航查询** `/system/menu/nav`：只返回 `DIR + MENU`；过滤条件为 `active`、`visible=true`、权限 `perms`（为 null 或 authorities 命中）、企业租户还需在权限池且 `scope=T`；平台租户是管理者不受池限制；祖先目录沿 `parentId` 补全但同样要求 `active && visible`（隐藏目录连同其下菜单一起隐藏）；无权限返回空数组而不是整棵树。
- **管理接口权限**：资源/租户/用户/角色/字典/API-Key 的每个接口都配 `@PreAuthorize`；权限点命名 `system:{domain}:{action}`（如 `system:tenant:list/create/update/delete`、`system:menu:list/create/update/delete`、`system:dict:list/create/update/delete`、`system:apikey:list/create/update/delete/authorize/sync/debug`）。

### 7.6 `session_version` 规则

`lx_sys_tenant.session_version` 是权限变更立即失效的唯一手段（JWT 内 `tsv` 与租户当前值比对，不一致返回 `SESSION_VERSION_MISMATCH(1103)` 并触发前端重新登录）。

必须递增的场景：

- 租户启停改变状态（目标状态与当前一致时不递增）；
- 角色授权集合实际变化（`assignResources` 非幂等分支）；
- 角色删除、用户绑定/变更角色；
- 其他改变权限集合的写操作。

不递增的场景：租户改名、改有效期/人数上限、重置密码等不影响鉴权的操作。递增统一通过 `TenantGateway.bumpSessionVersion` 的数据库侧自增语句，禁止先读后写。

### 7.7 API-Key 与 APISIX 集成边界

- 领域：`ApiKeyBind`、`OpenApiRoute`；表 `apisix_ak_custom_binds`（带 `tenant_id`）、`apisix_ak_custom_routes`、`apisix_openapi_routes`（后两张全局/关系表在 `ignore-tables`）。
- Secret 使用 AES-256-GCM 加密（`ApiKeySecretCipher`，密文格式 `AK:v1:Base64(iv+ciphertext+tag)`），主密钥来自 `LUCIDX_APIKEY_MASTER_KEY`（Base64 32 字节）；主密钥缺失/非法时拒绝写操作，绝不回退明文。Secret 明文只在创建/轮换返回一次，列表/详情/凭证查询永不返回。
- APISIX 侧验签、LucidX 侧授权：`ApisixAdminPort` 同步 Consumer（`username=AppKey`）、HMAC Credential（`key_id=AppKey`）与 OpenAPI 路由；路由写 `hmac-auth + acl`（`acl.allow_labels.ak_routes`）。
- Consumer 标签 `ak_routes` 只写“密钥启用 + 已绑定启用用户 + 租户 ACTIVE 未过期 + 路由 ACTIVE 且开启 ACL + 已授权”的路由码；任一条件不满足写 `__none__`，由 APISIX ACL 直接 403。
- 用户/租户状态变化通过事务提交后事件刷新消费者标签；`@Scheduled` 定时对账兜底；同步状态落 `sync_status/sync_message/last_sync_at`。
- 调试代理只接受相对 path，固定转发到配置的 `APISIX_GATEWAY_URL`，禁止任意 Host/URL（阻止 SSRF）；前端 WebCrypto 只生成签名头，Secret 保留在浏览器内存中。
- 真实 APISIX 联调依赖 `lucidx-deploy/apisix-cluster`（kind）与 `port-forward.ps1`；单元/集成测试使用 `ApisixAdminStub`，不依赖真实 APISIX。

### 7.8 内部契约硬约定（`lucidx-api-system`）

1. **内部路径统一** `/internal/{service}/**`（`SystemApiConstants.INTERNAL_PREFIX`），通过 `X-Lx-Internal-Token` 携带共享令牌；外部无法伪造（网关剥离 `X-Lx-*` 且内部接口再校验）。
2. **兜底失败关闭**：所有 `FallbackFactory` 返回 `R.fail(ErrorCode.REMOTE_CALL_FAILED, ...)`，绝不返回空对象/null/空权限集合；认证链路返回空对象会造成“系统挂了仍能登录”或“登录成功全 403”。
3. **兜底工厂不加 `@Component`**：契约模块包不在业务扫描路径下，由 `SystemApiFallbacks` 配置类统一注册，调用方显式 `@Import(SystemApiFallbacks.class)`。
4. **敏感 DTO 与不可变**：内部契约 DTO 才携带密码哈希等敏感字段，`toString()` 必须脱敏，列表字段用 `List.copyOf` 保持不可变；契约模块禁止依赖 starter 与服务实现（`enforce-api-purity`）。

---

## 8. 契约、Starter 与配置

### 8.1 Starter 能力矩阵

| Starter         | 自动装配类                         | 提供的能力                                                                                                                                                             | 配置前缀                           |
|-----------------|-------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------|
| web             | `LxWebAutoConfiguration`      | `GlobalExceptionHandler`、`TraceIdFilter`、`XssFilter`、`LxJacksonCustomizer`（Long→String、时间 ISO、忽略未知字段）、校验分组                                                        | `lucidx.web`                   |
| orm             | `LxOrmAutoConfiguration`      | `TenantLineHandler`、`RowIsolationStrategy`、`MetaObjectHandler`、连接预算与拦截器链（租户忽略 → 租户 → 数据范围 → 分页） | `lucidx.orm` / `lucidx.tenant` |
| resource-server | `LxSecurityAutoConfiguration` | `SecurityFilterChain`、JWT 权限映射、`ClaimBasedTenantResolver`、`TenantContextFilter`、401/403 JSON                                                                      | `lucidx.security`              |
| redis           | `LxRedisAutoConfiguration`、`LxLettuceAutoConfiguration` | 带租户段 `lucidx:{tenantCode}:{key}` 的 Key 序列化（`TenantAwareKeySerializer`）、JSON 序列化、`LxLock` 分布式锁                                                                     | `lucidx.redis`                 |
| logging         | `LxLoggingAutoConfiguration`、`LxReactiveTraceAutoConfiguration`、`LxMetricsAutoConfiguration` | `LxMdcContext`（traceId/tenantCode）、Logbook 条件过滤、LogbookFilter order `-80`                                                                                         | `lucidx.logging`               |
| datascope | `LxDataScopeAutoConfiguration`、`LxFieldPermissionAutoConfiguration` | 行级过滤、SQL 结构缓存和字段保护 | `lucidx.datascope` |
| audit | `AuditAutoConfiguration`、`AuditTransportAutoConfiguration` | 审计切面与带租约的批量传递 | `lucidx.audit` |
| storage | `StorageAutoConfiguration` | 本地和 S3 兼容的私有对象存储 | `lucidx.storage` |
| notify | `NotifyAutoConfiguration` | 站内信、SMTP 和 Webhook 通道 | `lucidx.notify` |
| resilience | `HttpResilienceAutoConfiguration` | WebClient 分目标隔离、超时、熔断与 Feign 共用预算参数 | `lucidx.http` |
| gateway         | `LxGatewayAutoConfiguration`  | `LxTenantKeyResolver`、`LxHeaderSanitizeFilter`、`LxGrayFilter`；排在 `GatewayAutoConfiguration` 之前                                                                    | `lucidx.gateway`               |

### 8.2 Starter 自动装配铁律

| # | 规则                                                                                                                                            |
|---|-----------------------------------------------------------------------------------------------------------------------------------------------|
| 1 | 自动装配类必须在 `com.lucidx.common.{capability}.autoconfigure`，禁止落入业务 `@ComponentScan` 可见包（ArchUnit 强制）                                              |
| 2 | 使用 `@AutoConfiguration`；需要抢顺序的显式 `before = ...`（security 在 `SecurityAutoConfiguration` 之前，gateway 在 `GatewayAutoConfiguration` 之前）            |
| 3 | 每个能力带 `@ConditionalOnClass` 与 `enabled` 开关（`@ConditionalOnProperty(prefix="lucidx.{capability}", name="enabled", matchIfMissing=true)`）       |
| 4 | 每个 `@Bean` 带 `@ConditionalOnMissingBean`，允许业务覆盖（`@ConditionalOnMissingBean(name=...)` 用于具名 Filter 注册）                                         |
| 5 | 禁止 `@ComponentScan` 扫业务包；starter 不携带任何业务实体/建表假设；不在 `@Bean` 方法签名里引用可选依赖的框架类型（WebFlux 引入 Servlet starter 时需要嵌套配置类条件隔离）                          |
| 6 | 自动装配类写入 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`；提供 `additional-spring-configuration-metadata.json` |
| 7 | 配置项前缀 `lucidx.{capability}`；默认值写在配置属性字段上，不在 YAML 里重复给默认值；敏感项只允许 `${ENV_VAR:}`                                                                 |
| 8 | 每个 starter 必须有 ApplicationContextRunner 四件套测试：缺条件不装配 / 有条件装配 / 开关关闭不装配 / 业务 Bean 可覆盖                                                          |

### 8.3 配置分层：仓库 vs Nacos

| 配置类型                     | 位置                                          | 示例                                                                                                    |
|--------------------------|---------------------------------------------|-------------------------------------------------------------------------------------------------------|
| 结构性策略（必须随代码评审、不能被配置刷新覆盖） | 服务 `src/main/resources/application.yaml`    | `lucidx.security.permit-all`、`lucidx.tenant.ignore-tables`、MyBatis-Plus 映射、APISIX/内部令牌的环境占位符          |
| 环境相关配置（按环境变化、可能含凭据）      | Nacos（LucidX 专用 namespace / group `LUCIDX`） | `application-common.yaml`、`shared-db.yaml`、`lucidx-system.yaml` 等：数据源、连接池、Redis、服务端口、smoke marker     |
| 机密值                      | 仅环境变量（`.env` 已忽略，`env.example` 只放模板）        | `NACOS_*`、`DB_*`、`INTERNAL_API_TOKEN`、`JWT_JWK_SET_URI`、`LUCIDX_APIKEY_MASTER_KEY`、`APISIX_ADMIN_KEY` |

- 服务通过 `spring.config.import` 显式导入 Nacos Data ID（`optional:nacos:...`），关闭 SCA 重复校验（`spring.cloud.nacos.config.import-check.enabled=false`）。
- `SystemBootstrapConfigTest` 必须守护：Nacos 导入项、permit-all 清单、ignore-tables 全量、内部令牌/JWT 地址来自环境变量、下划线转驼峰开启。新增配置文件或结构性项要同步该测试。
- Nacos 配置发布使用 ASCII 入口 `lucidx-deploy/nacos/Publish-NacosConfig.ps1`。它调用 `scripts/ops_nacos.py`，经 HTTPS 发送 UTF-8 内容，校验业务状态并逐项回读比对。更新前留存快照，按[配置操作手册](ops/README.md#nacos-配置)串行发布。

### 8.4 日志与 JSON 口径

- `logback-spring.xml` 只负责按 profile 选择片段：`springProfile name="json"` 内 include `lucidx-logback-json.xml` 并引用 `LX_JSON`；`springProfile name="!json"` 内 include `lucidx-logback-include.xml` 并引用 `LX_CONSOLE`。**禁止无条件 include**（未引用 appender 会产生 `Appender named [LX_JSON] not referenced` 警告）。
- MDC 键统一为 `traceId`、`tenantCode`（取自 `LxConstants`）；跨线程传递用 `LxMdcContext.wrap`，不要直接操作 MDC 字面量。
- Jackson 统一口径由 `LxJacksonCustomizer`：忽略未知字段、时间 ISO-8601、`Long`/`long` 输出字符串；`R<T>` 的 `isSuccess()` 会被 Jackson 序列化为 `success` 字段，但前端仍以 `code` 为唯一判据。
- 请求体日志由 Logbook 条件装配，按路径排除敏感接口，默认不记录 body；禁止在日志中输出密码、Token、Secret、内部令牌。

---

## 9. 异常、响应与日志

### 9.1 统一响应与错误码

- `R<T>` 定义在 `lucidx-core`：字段 `code / msg / data / traceId`，`code == 0` 为成功，`msg` 为 null 时归一化为空串；前端拦截器只以 `code` 判定成功，页面不要写 `if (res.code === 200)`。
- `ErrorCode` 分段：`0` 成功；`1001 PARAM_INVALID`、`1002 NOT_FOUND`、`1003 CONFLICT`、`1004 OPERATION_REJECTED`、`1005 REMOTE_CALL_FAILED`；`1101 TENANT_REQUIRED`、`1102 TENANT_DISABLED`、`1103 SESSION_VERSION_MISMATCH`、`1104 CROSS_TENANT_DENIED`、`1105 TENANT_QUOTA_EXCEEDED`；`401 UNAUTHORIZED`、`403 FORBIDDEN`、`500 SYSTEM_ERROR`。新增错误码遵循分段，不随意复用。
- `ServiceException` 承载业务码与用户可读中文消息；提供 `of(ErrorCode, args)`、`paramInvalid(...)` 便捷构造。非预期异常一律包装为 `SYSTEM_ERROR`，不把堆栈细节返回给调用方。
- 非 Web 场景（SDK/批处理/工具）使用 `LxPreconditions` 抛同一套 `ServiceException`；Web 入参先用 Jakarta Validation（`@NotBlank`、`@Size`、`@Pattern` 等）在 adapter 拦下，再由领域层做业务校验。

### 9.2 `GlobalExceptionHandler` HTTP 映射（固定口径）

| 场景                                                                                                                                                                        | HTTP 状态   | `R.code`    |
|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------|-------------|
| `ServiceException`（默认业务失败，如冲突/不存在）                                                                                                                                        | 200       | 业务码（如 1003） |
| `ServiceException` code=401                                                                                                                                               | 401       | 401         |
| `ServiceException` code=403                                                                                                                                               | 403       | 403         |
| `ServiceException` code=500                                                                                                                                               | 500       | 500         |
| 绑定/参数校验失败（`MethodArgumentNotValidException`、`BindException`、`ConstraintViolationException`、`HandlerMethodValidationException`、缺参、类型不匹配、`HttpMessageNotReadableException`） | 400       | 1001        |
| 路径不存在 `NoResourceFoundException`                                                                                                                                          | 404       | 1002        |
| 请求方法不支持 / Content-Type 不支持                                                                                                                                                | 405 / 415 | 1001        |
| 未捕获异常                                                                                                                                                                     | 500       | 500         |

- 业务异常默认 HTTP 200：前端拦截器按 `R.code` 处理，避免“角色编码已存在”这类正常分支在浏览器控制台刷 4xx 红色报错。
- `HttpMessageNotReadableException` 返回固定“请求体格式错误”，不暴露 Jackson 类名与字段结构。
- 500 异常只在服务端记录脱敏后的类型、定位信息和 traceId，禁止携带原始 URL、头、正文或异常中的凭据。响应体通过 `withTraceId(TraceContext.get())` 回填 traceId。401/403 由 `LxJsonAuthenticationEntryPoint` / `LxJsonAccessDeniedHandler` 输出 JSON `R`，不返回空 body。

### 9.3 日志写法

- 使用 `LoggerFactory.getLogger(Class)`；关键写操作记录业务标识与结果（如 `角色授权完成 roleId={}, selected={}, expanded={}`），失败按级别记录异常；不打印敏感字段与完整请求体。
- 日志与审计分离：审计字段由 ORM starter 自动填充 `created_by/created_at/updated_by/updated_at`；业务审计/登录日志由 logging starter 的 MDC 与 Logbook 提供，禁止在业务日志里拼装未脱敏的密码/Secret。

---

## 10. 测试与质量门禁

### 10.1 测试分层与必写测试

| 层            | 手段                                                 | 覆盖要求                                                                         |
|--------------|----------------------------------------------------|------------------------------------------------------------------------------|
| 领域单元测试       | JUnit 5 + AssertJ，无 Spring 上下文                     | 所有聚合/值对象/领域服务（如 `TenantTest`、`ResourceTreeExpanderTest`、`ApiKeyDomainTest`）  |
| Starter 装配测试 | `ApplicationContextRunner`                         | 每个 starter 的四件套（见 §8.2）                                                      |
| 架构守护         | ArchUnit `LxArchitectureRuleLibrary`               | 每个业务服务必须有一个 `@AnalyzeClasses` 测试类引入规则库                                       |
| 持久化集成测试      | Testcontainers PostgreSQL 16 + 真实 MyBatis-Plus 拦截器 | 服务级 `AbstractPersistenceIntegrationTest`，独立 schema `lx_system_test`，关闭 Nacos |
| 迁移/种子测试      | Flyway `clean/migrate` 到目标版本 + `JdbcTemplate` 断言   | 每次新增 V 迁移/R 种子都补用例（含物理删除/幂等/约束）                                              |
| 契约与外部客户端测试   | Mockito/Stub（如 `ApisixAdminStub`）                  | 外部 Admin API 协议、失败关闭兜底                                                       |
| 前端单元         | Vitest + Vue Test Utils                            | composables、纯函数、组件、页面交互                                                      |
| 前端 E2E       | Playwright                                         | 登录导航、租户/角色/用户链路、字典、API-Key、菜单管理                                              |

### 10.2 关键测试约定

- **多租户隔离三断言**：每个租户域继承 `TenantIsolationTestSupport`，实现 4 个钩子，必须覆盖：
    1. 租户 A 写入的数据，租户 B 查询为空；
    2. 平台全租户视图能看到所有租户数据且记录落在正确租户；
    3. 跨租户写操作必须落到发起租户（而不是上下文里的其他身份）。
- **不得 mock 的红线**：多租户拦截器、`JwtAuthenticationConverter`、时间获取（必须注入 `Clock`，不要 `LocalDateTime.now()`/`sleep` 等待）。
- **Testcontainers 说明**：`AbstractPersistenceIntegrationTest` 已标注 `@Testcontainers(disabledWithoutDocker = true)` 与 `@SpringBootTest`，子类**不要重复标注 `@Testcontainers`**；容器由 `LxPostgresContainer`/`LxRedisContainer` 单例管理；容器用例通过 `-Dlucidx.testcontainers=true` 开启，默认跳过。
- **迁移测试**：`BaselineMigrationTest`（V1/V2 版本迁移、14 张表齐全、无 `del_flag`、普通唯一索引、重复迁移幂等、物理删除后编码复用）、`TenantSeedTest`（平台租户固定主键与幂等）、`DictMigrationTest`、`ApiKeyMigrationTest`、`ResourceSeedTest`（行数、结构、幂等、BUTTON/API `perms` 对应）；产品包/租户套餐/超权角色清理由 `ProductPackageTest` 与 `ProductPackageServiceIntegrationTest` 覆盖。
- **Entity/DO 一致性**：每个 DO 对应一个 `EntityDataObjectConsistencyTest` 子类，调用 `assertConsistentAndComplete`，防止字段类型不一致被 `BeanUtils` 静默跳过。
- **ArchUnit 接线**：见 §3.3；不要把 `@AnalyzeClasses` 写在基类期望子类继承。
- **API-Key 验收**：集成测试用 `ApisixAdminStub` 校验 Consumer/HMAC/路由同步与标签；真实 APISIX 由 Playwright `e2e/apikey.spec.ts` 在 kind 集群上联调（未授权 403 → 授权 200、轮换旧 Secret 401/新 200、禁用 403/启用 200、删除清理）。
- **前端测试习惯**：jsdom 中 stub `ResizeObserver` 与 `Element.prototype.scrollIntoView`；Reka Dialog 通过 Portal 渲染到 `document.body`，断言与操作要查 `document.body` 并 `enableAutoUnmount(afterEach)`；Playwright 需要 `E2E_PASSWORD`（及按环境设置 `E2E_BASE_URL`、`E2E_SKIP_WEBSERVER=1`）。
- **覆盖率思路**：不设全量覆盖率门禁；优先保证 `lucidx-common/*` 与 `domain/` 的纯逻辑覆盖，adapter/infrastructure 由集成/E2E 兜底。

### 10.3 构建与提交前门禁

```powershell
# 后端：单测 + ArchUnit + 可选 Testcontainers 集成
mvn verify
mvn verify "-Dlucidx.testcontainers=true"

# 前端
cd lucidx-fe
npm run test:unit
npm run lint
npm run type-check
npm run format:check
npm run build
# E2E（需先启动 gateway/auth/system 与前端）
# 隔离验收在进程内生成临时密码，不使用开发环境凭据
python -u lucidx-deploy/scripts/run_local_stack.py stack

# 编码扫描
powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Test-TextEncoding.ps1
```

- PowerShell 下 `-D` 参数带逗号/点号必须整体加引号（见 §2.4）；`mvn -pl <module> -am test` 可能命中本地仓库旧 jar，模块级验证优先 `mvn -pl <module> test`（依赖模块先 install）。
- 前端 ESLint + oxlint 零 warning/error、`vue-tsc --build` 通过、Prettier 检查通过、生产构建通过；E2E 变更必须同步检查 console 无错误。

---

## 11. 全栈速查

### 11.1 前端目录与分层边界

```text
lucidx-fe/src/
├── api/             # axios 请求函数（http.ts 统一拦截器）+ 按域 API
├── components/
│   ├── ui/          # LxButton / LxInput / LxSelect / LxDialog / LxDrawer / LxSwitch / LxDatePicker / LxInputNumber / LxIcon / LxStatusTag
│   ├── data/        # LxDataTable / LxPagination / LxFilterBar / LxTreeSelect
│   └── patterns/    # LxPageHeader / LxEmptyState
├── composables/     # useTable / useToast / useDict / useApiKeySign
├── directives/      # v-perm
├── layouts/         # BasicLayout（侧栏 / 顶栏 / 移动端抽屉）
├── router/          # 静态路由 + 动态路由注册（resource_code 为路由名）
├── stores/          # auth / menu / appearance / dict
├── styles/tokens/   # primitive.scss → semantic.scss
├── types/           # TS 契约（ID 用 string）
├── utils/           # JWT 解码等
└── views/           # login / workspace / system/{tenant,user,role,resource,dict,apikey}
```

`eslint-plugin-boundaries` 方向（只约束项目内 import，第三方依赖放行）：

| 层             | 可依赖项目层                                                   |
|---------------|----------------------------------------------------------|
| `ui`          | ui、styles、shared、types（禁止 api/stores/data/patterns）      |
| `data`        | data、ui、composables、styles、shared、types                  |
| `patterns`    | patterns、data、ui、styles、shared、types                     |
| `composables` | composables、styles、shared、types                          |
| `stores`      | stores、api、shared、types                                  |
| `api`         | api、shared、types                                         |
| `router`      | router、layouts、views、stores、shared、types                 |
| `views`       | 以上全部 + api/stores/directives/layouts/router/styles/types |

### 11.2 前端请求层与权限

- `src/api/http.ts` 默认请求 `/bff/api`，超时 15 秒。同源 Cookie 由浏览器管理，写入必须带 `X-CSRF-Token`。只解包 `R.code === 0` 的 `data`，错误封装为 `ApiError`。仅 BFF 持有 OAuth2 令牌。
- 401 处理：模块级单飞 `refreshPromise` 只触发一次刷新，成功后 `_retry=true` 重放原请求；`/oauth2/` 请求不重试；刷新失败或 `1102/1103` 清会话并登出；403 由回调 toast，不跳转。
- `auth` store 在内存中保存 profile 与 CSRF，刷新页面后调用 BFF 恢复。仅可选择记住租户编码和用户名。`hasPermission` 支持 `*` 与 `:*` 后缀通配。
- `v-perm` 指令：无权限时 `element.remove()`；仅用于隐藏必然 403 的按钮/操作，**不承担安全职责**，后端 `@PreAuthorize` 是唯一防线。
- `menuStore` 只保存导航树与已注册路由名单，不做权限判断；动态路由 `name` 使用 `resource_code`，刷新时从 sessionStorage 缓存重建，具体路由必须在 catch-all 404 之前注册。
- 页面生产代码不要写 `if (res.code === 200)`；API 函数通过 `http.get/post/put/delete` 直接返回业务数据，TS 类型中 ID 与 `total` 用 `string`。

### 11.3 样式与组件约定

- 两阶令牌：`--p-*`（primitive）只在 `styles/tokens/semantic.scss` 内引用；组件/页面**只允许引用 `--c-*`**（颜色、间距、字号、圆角、阴影、动效）。
- 主题：根元素 `data-theme="light|dark"`（`appearance` store 持久化 `lucidx-appearance-theme`），密度 `data-density="compact"`，动效 `prefers-reduced-motion` 与 `data-motion="reduced"` 降级。
- 组件：`Lx*` 前缀，BEM 类名 `.lx-button` / `.lx-button--primary` / `.lx-button__progress`，`data-variant/data-size` 便于测试；样式使用 `<style scoped lang="scss">`，不硬编码颜色/间距。
- 页面模式：`LxPageHeader` + 筛选工具栏 + `LxDataTable` + `LxPagination` + `LxDialog`/`LxDrawer`；复杂表单拆 `components/XxxFormDialog.vue`，领域纯逻辑抽 `menuTree.ts/menuForm.ts` 之类文件并写 Vitest；删除/危险操作用统一 `LxDialog` 确认框，不用 `window.confirm`；保存/删除有 loading、成功 toast、失败内联或 toast 提示。
- 视觉方向为 **Framed Sheet Workspace**：浅色框架 + 白色工作页、IBM Plex Sans/Mono、近黑主操作、青蓝状态强调；修改页面需在浅色/深色与 1440px/窄屏下复查，不能出现页面整体横向溢出（表格内部滚动允许）。

### 11.4 SQL / 脚本 / 部署速查

- SQL 目录与打包映射见 §6.3；不要在服务 `src/main/resources` 下另建一份迁移 SQL。
- 开发/演示手工脚本（`lucidx-deploy/sql/dev/seed-platform-admin.sql`）仅用于本机，不打包进 Flyway；密码 `Passw0rd!` 仅限本地。
- `.env` 已被 git 忽略，凭据只放本地/部署环境；`env.example` 只做变量名模板。
- PowerShell 脚本只写 ASCII；读取文件必须显式 UTF-8（避免 PS 5.1 按 ANSI/GBK 解码）；Nacos 发布用 UTF-8 百分号编码并以 `byte[]` 发送、回读逐字节比对。
- 提交前跑编码扫描 `Test-TextEncoding.ps1`，出现 BOM / 非法 UTF-8 / U+FFFD / 二次编码残留必须修复。

---

## 12. 新功能检查清单

### 后端与架构

- [ ] 新模块/依赖遵守 R1~R6；子模块 POM 不写版本号；跨服务只能依赖 `lucidx-api-*`。
- [ ] 业务域按 COLA 四层落位；adapter 不写业务、app 不碰 Mapper/DO、domain 不依赖框架、infrastructure 只做实现。
- [ ] 新 Gateway 方法语义化命名；单条读返回 `Optional`，分页返回 `PageResult`；DO 不穿透到 app/adapter/domain。
- [ ] 实体使用不可变 + `create/restore` + 行为方法；业务校验在领域层，应用层只编排。
- [ ] 写用例 `@Transactional`；读用例 `@Transactional(readOnly = true)`；外部联动走事务提交后事件或同步状态 + 对账。
- [ ] 对外接口 `@PreAuthorize` 权限与 `R__resource_seed.sql` 的 BUTTON/API `perms` 一致；路径参数覆盖请求体 ID。
- [ ] 内部契约路径 `/internal/system/**` + `X-Lx-Internal-Token`；Feign 兜底失败关闭；`SystemApiFallbacks` 已 `@Import`。
- [ ] `ErrorCode` 分段正确；可预期失败抛 `ServiceException`，不吞异常、不返回堆栈；响应 `R<T>` 带 traceId。

### 数据、租户与安全

- [ ] 新表已带 `tenant_id`，或已加入 `application.yaml` 的 `ignore-tables`、`SystemBootstrapConfigTest` 与集成测试基类。
- [ ] 跨租户 Mapper 方法名符合 ArchUnit 约定并标 `@TenantIgnore(reason)`；显式租户查询不手写 `tenant_id` 条件。
- [ ] 新增迁移只追加 `V{n}__说明.sql`，已上线脚本未改；种子使用 `ON CONFLICT DO NOTHING` 幂等。
- [ ] 无 `del_flag` / `@TableLogic`；删除同步清理关系表并保持单事务；唯一约束为普通唯一索引。
- [ ] 更新使用显式 SET（允许清空 null 语义）；并发需要时使用 `id + version` 条件更新；唯一键冲突翻译为 `CONFLICT`。
- [ ] 会改变权限集合的操作正确递增 `session_version`；幂等操作不误递增；数据库侧自增不先读后写。
- [ ] 密码、Secret、Token、内部令牌不落日志、不返回明文、不写进错误响应。
- [ ] `visible=false` 导航过滤、`@TenantIgnore`、权限池/资源树等改动已覆盖对应测试。

### 前端

- [ ] 新组件放对应层，未越层 import（`ui/data/patterns/composables/stores/api/views` 边界）。
- [ ] 只使用 `--c-*` 语义令牌；无硬编码颜色/间距；`<style scoped lang="scss">`；不引入第四套样式体系。
- [ ] API 函数走 `src/api/`；ID/`total` 用 `string`；不写 `res.code === 200`。
- [ ] 权限按钮使用 `v-perm` 且与后端 `@PreAuthorize` 同名；不把前端权限当安全边界。
- [ ] 表单/删除操作有 loading、成功 toast、失败提示；危险操作使用 `LxDialog` 确认；空态/错误态可重试。
- [ ] 新增交互有 Vitest 用例；核心链路补 Playwright E2E，且浅色/深色/窄屏无布局溢出。

### 测试与门禁

- [ ] 领域纯逻辑有单元测试；ArchUnit 自动守护已接入；新 Gateway/Mapper 有集成或迁移测试。
- [ ] 新 Starter 能力补齐 ApplicationContextRunner 四件套；新 starter 自动装配类位于 `autoconfigure` 包且带 `enabled` 开关。
- [ ] `mvn verify`（必要时 `-Dlucidx.testcontainers=true`）、前端 `test:unit`、`lint`、`type-check`、`format:check`、`build` 全绿。
- [ ] 影响接口/权限/SQL/前端交互的变更同步更新 `docs/adr/`、`docs/implementation/` 或活跃计划；已完成计划归档到 `docs/archive/plans/`。

### Code Review 一票否决项

- Controller 直调 Mapper/Gateway；app 中拼 SQL/Wrapper；domain import Spring Web/Servlet/MyBatis。
- 在服务端开启 CORS；未配置内部令牌却放行 `/internal/**`；Feign 兜底返回 `null`/空权限。
- Mapper 跨租户查询未标 `@TenantIgnore`；新表带 `tenant_id` 却误入 `ignore-tables`（或相反）。
- 新增 `del_flag` 逻辑删除；修改已上线 Flyway 迁移；种子不幂等。
- 权限变更未递增 `session_version`，或幂等操作无故递增导致全员掉线。
- 前端 `ui/data/patterns` 越层引用 api/stores；页面绕过 `api/` 直连 axios。
