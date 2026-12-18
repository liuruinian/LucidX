# LucidX 框架设计（v0.1 垂直切片）

| 项     | 内容                                         |
|-------|--------------------------------------------|
| 项目    | LucidX —— 快速开发型 SaaS 多租户微服务平台基础框架          |
| 仓库    | https://github.com/liuruinian/LucidX       |
| 文档版本  | v1.0（设计定稿）                                 |
| 日期    | 2026-12-14                                 |
| 技术栈基线 | 见 `2026-12-14-LucidX-tech-stack-design.md` |
| 来源仓库  | `scoc-service`（CMP-SCOC）                   |
| 状态    | 六节设计已逐节评审通过，待转入实施计划                        |

---

## 0. 决策记录

### 0.1 技术与架构决策

| #  | 决策     | 结论                                                                 | 主要理由                                |
|----|--------|--------------------------------------------------------------------|-------------------------------------|
| D1 | 租户隔离模型 | **混合**：默认 `ROW` + `IsolationStrategy` SPI 预留 `SCHEMA`/`DATASOURCE` | 不为少数大客户牺牲 90% 租户的开发效率；v0.1 只实现 ROW  |
| D2 | JDK 基线 | **21 LTS**                                                         | 新项目无历史包袱，可用虚拟线程与 JEP 400 默认 UTF-8   |
| D3 | 前端形态   | **单体 SPA + 业务域模板**                                                 | 微前端的运维成本对内部平台不划算                    |
| D4 | 分布式事务  | **本地消息表 + 幂等**，不上 Seata                                            | Seata AT 对 PostgreSQL 支持一般，运维重      |
| D5 | 服务粒度   | 先 4 个：`gateway`/`auth`/`system`/`module-demo`                      | 业务域按需再拆                             |
| D6 | 代码生成器  | **CLI + Web 双入口，共享单内核**                                            | 避免两套模板分叉                            |
| D7 | AI 能力域 | **剥离**                                                             | AgentScope 会牵制 Spring 版本，独立性过强，另仓承载 |
| D8 | 数据库迁移  | **Flyway**                                                         | 替代裸 SQL 脚本，迁移可版本化、可回滚               |

### 0.2 建设路径

| #  | 决策      | 结论                                                         |
|----|---------|------------------------------------------------------------|
| P1 | 第一版建设路径 | **路径 C：垂直切片** —— 先走通"登录 → 切租户 → 生成器产出的业务域"，剩余 starter 按需回迁 |

选择理由：路径 A（复制-裁剪）的"快"是假快，会继承 `scoc-service` 的业务残留与技术债；路径 B（空仓从零）的"干净"是假干净，会重复踩 Nacos 403、springdoc 冲突、GBK 解析等已验证的坑。只有路径 C 能在最短时间内验证这个框架最核心的假设——**代码生成器能否真的把新业务域的启动成本压下来**。若该假设不成立，框架的存在意义需重新讨论。

---

## 1. 模块拓扑与依赖 DAG

### 1.1 目录结构

```text
LucidX/
├── lucidx-parent/                       # 父 POM：编码、插件、私仓、镜像
├── lucidx-dependencies/                 # BOM：唯一版本锁定点
│
├── lucidx-common/
│   ├── lucidx-core/                     # R / ServiceException / 工具 / 常量
│   ├── lucidx-dto/                      # 分页、通用 VO
│   └── lucidx-tenant-spi/               # TenantContext / @TenantIgnore / IsolationStrategy
│
├── lucidx-starters/
│   ├── lucidx-web-spring-boot-starter                  # v0.1
│   ├── lucidx-orm-spring-boot-starter                  # v0.1
│   ├── lucidx-resource-server-spring-boot-starter      # v0.1
│   ├── lucidx-redis-spring-boot-starter                # v0.1
│   ├── lucidx-logging-spring-boot-starter              # v0.1
│   ├── lucidx-gateway-spring-boot-starter              # v0.1
│   ├── lucidx-audit-spring-boot-starter                # v0.2
│   ├── lucidx-minio-spring-boot-starter                # v0.2
│   ├── lucidx-kafka-spring-boot-starter                # v0.2
│   ├── lucidx-job-spring-boot-starter                  # v0.2
│   ├── lucidx-flowable-spring-boot-starter             # v0.2
│   ├── lucidx-openapi-spring-boot-starter              # v0.3
│   ├── lucidx-idempotent-spring-boot-starter           # v0.3
│   └── lucidx-datascope-spring-boot-starter            # v0.3
│
├── lucidx-api/
│   └── lucidx-api-system/               # Feign 契约 + DTO，不含实现
│
├── lucidx-services/
│   ├── lucidx-gateway/                  # :8080
│   ├── lucidx-auth/                     # :8081
│   ├── lucidx-system/                   # :8082
│   └── lucidx-module-demo/              # :8083（生成器产出，用于验证）
│
├── lucidx-tooling/
│   ├── lucidx-codegen/                  # 代码生成器（core + cli + web）
│   ├── lucidx-archetype/                # 业务域脚手架
│   └── lucidx-test-support/             # Testcontainers 基类 + ArchUnit 规则
│
├── lucidx-fe/                           # Vue 3 前端
└── lucidx-deploy/                       # docker / nacos / sql / docs
```

### 1.2 六条硬规则（Maven Enforcer 固化）

| #  | 规则                                                          | 被约束的问题                                   |
|----|-------------------------------------------------------------|------------------------------------------|
| R1 | `common-*` 不得依赖任何 `starter`                                 | 循环依赖；代码生成器与未来 SDK 无法复用 common            |
| R2 | `starter` **之间禁止相互依赖**                                      | 一个 starter 拖入半个平台                        |
| R3 | starter 引入他人能力必须 `<optional>true</optional>` + 调用方显式声明      | 传递依赖污染                                   |
| R4 | `services` 之间禁止编译期依赖，只准依赖 `lucidx-api-*`                    | 服务无法独立部署                                 |
| R5 | 只有 `lucidx-services/*` 含 `@SpringBootApplication`，且该模块不可被依赖 | `Unable to find main class` / fat-jar 嵌套 |
| R6 | `common-core` 不得依赖 `spring-web` / `mybatis` / `redisson`    | 生成器、SDK、批处理无法复用                          |

规则以 `maven-enforcer-plugin` 的 `bannedDependencies` 实现，违规即构建失败，不依赖 code review 自觉。

### 1.3 v0.1 服务与端口

| 服务                   | 端口   | 职责                    | 依赖 starter                                     |
|----------------------|------|-----------------------|------------------------------------------------|
| `lucidx-gateway`     | 8080 | 统一入口、JWT 验签、租户头注入、路由  | gateway / resource-server / logging            |
| `lucidx-auth`        | 8081 | OAuth2.1 授权、JWT 签发、会话 | resource-server / redis / logging + api-system |
| `lucidx-system`      | 8082 | 租户、用户、角色、资源、字典、审计     | web / orm / resource-server / redis / logging  |
| `lucidx-module-demo` | 8083 | 生成器产出的示例业务域           | 同 system                                       |
| `lucidx-fe`（dev）     | 3000 | 前端                    | —                                              |

### 1.4 命名约定

| 维度         | 约定                                                                 | 示例                                     |
|------------|--------------------------------------------------------------------|----------------------------------------|
| groupId    | `com.lucidx`                                                       | —                                      |
| artifactId | `lucidx-{能力}-spring-boot-starter` / `lucidx-{服务}`                  | `lucidx-orm-spring-boot-starter`       |
| Java 包     | `com.lucidx.{层}.{域}`                                               | `com.lucidx.system.app.service`        |
| 自动装配类      | `Lx{能力}AutoConfiguration`（须位于 `com.lucidx.common.*.autoconfigure`） | `LxOrmAutoConfiguration`               |
| 数据库表       | `lx_{模块}_{实体}`                                                     | `lx_sys_tenant`、`lx_sys_role_resource` |
| 前端组件       | `Lx*`                                                              | `LxButton`、`LxDataTable`               |
| 前端令牌       | `--p-*`（原子）→ `--c-*`（语义）                                           | `--c-brand-500`                        |

### 1.5 与 scoc-service 的三处主动偏差

| 偏差                                                 | 原因                                                                               |
|----------------------------------------------------|----------------------------------------------------------------------------------|
| starter 命名改为官方第三方后缀 `lucidx-*-spring-boot-starter` | 符合 Spring Boot 一贯约定，IDE 与工具链识别更准                                                 |
| `tenant-spi` 从 `common-core` 拆出独立模块                | 现状 `cmp-scoc-common-core` 同时装 `TenantContext`、Jackson 配置、限流、OpenAPI 签名工具，体积与耦合过大 |
| v0.1 只保留一个 `api` 契约模块                              | 现状 6 个契约模块中多个为空壳，违背 YAGNI                                                        |

---

## 2. 多租户与权限模型

### 2.1 隔离策略 SPI

```java
public interface IsolationStrategy {
    IsolationMode mode();
    void bind(TenantDescriptor tenant);
    void clear();
    String resolveSchema(TenantDescriptor t);
    String resolveDataSourceKey(TenantDescriptor t);
}
```

| 模式           | 实现                                              | 表结构要求                   | 版本   |
|--------------|-------------------------------------------------|-------------------------|------|
| `ROW`        | `TenantLineInnerInterceptor` 追加 `tenant_id = ?` | 业务表必须有 `tenant_id`      | v0.1 |
| `SCHEMA`     | `SET search_path` / `currentSchema`             | 每租户一套 DDL，全局表放 `public` | 预留   |
| `DATASOURCE` | `dynamic-datasource` 路由                         | 每租户独立库                  | 预留   |

`lx_sys_tenant.isolation_mode` 字段在 v0.1 建立，接口先留好；SCHEMA/DATASOURCE 在无真实大客户前不实现。

### 2.2 租户上下文与过滤器链

```java
public record LxTenant(
    Long   tenantId,
    String tenantCode,
    IsolationMode isolation,
    boolean platformWide,   // 平台全租户视图（只读）
    String actingBy,        // 超管代入时的真实操作者
    long   sessionVersion
) {}
```

| order   | Filter                             | 职责                                                                           |
|---------|------------------------------------|------------------------------------------------------------------------------|
| -300    | `TraceIdFilter`                    | 生成/透传 traceId                                                                |
| -100    | Spring Security `FilterChainProxy` | JWT 验签、构建 `Authentication`                                                   |
| **-90** | `TenantContextFilter`              | 从**已验签**的 `Authentication` 取 claims，建 `LxTenant`，校验租户状态/到期/`session_version` |
| -80     | `LogbookFilter`                    | 出入参日志（此时租户已就绪，日志可带 tenantCode）                                               |

> 相对 scoc-service 的调整：现状 `TenantContextFilter` 排在 Security 之前并自行解析 JWT；LucidX 挪到 Security 之后，复用 `Authentication`——少一次解析、少一份密钥来源，并天然避免"未认证请求被建出上下文"。

### 2.3 三种身份模式

| 模式    | 判据                                     | `platformWide`          | 数据范围      |
|-------|----------------------------------------|-------------------------|-----------|
| 平台全租户 | 平台租户 + `ROLE_ADMIN` + 未带 `X-Tenant-ID` | `true`                  | 跨租户**只读** |
| 企业自身  | 普通租户 JWT                               | `false`                 | 仅本租户      |
| 超管代入  | 平台租户 + `ROLE_ADMIN` + `X-Tenant-ID`    | `false`，`actingBy` = 超管 | 目标企业      |

**硬约束**：`platformWide` 必须由「租户类型 + 角色」联合判定。只看 `ROLE_ADMIN` 会让代入企业视图的租户管理员被误判为跨租户，导致写操作逃逸租户边界。

### 2.4 核心表（v0.1 七张）

```sql
-- 租户
CREATE TABLE lx_sys_tenant (
  id              BIGINT PRIMARY KEY,
  tenant_code     VARCHAR(64)  NOT NULL,
  tenant_name     VARCHAR(128) NOT NULL,
  tenant_type     VARCHAR(16)  NOT NULL DEFAULT 'ENTERPRISE',
  isolation_mode  VARCHAR(16)  NOT NULL DEFAULT 'ROW',
  schema_name     VARCHAR(64),
  ds_key          VARCHAR(64),
  status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
  expire_at       TIMESTAMPTZ,
  max_users       INT,                                    -- NULL = 回落产品包额度
  session_version BIGINT       NOT NULL DEFAULT 0,
  created_by VARCHAR(64), created_at TIMESTAMPTZ DEFAULT now(),
  updated_by VARCHAR(64), updated_at TIMESTAMPTZ DEFAULT now()
);
CREATE UNIQUE INDEX uk_lx_tenant_code ON lx_sys_tenant(tenant_code);

-- 用户
CREATE TABLE lx_sys_user (
  id            BIGINT PRIMARY KEY,
  tenant_id     BIGINT       NOT NULL,
  username      VARCHAR(64)  NOT NULL,
  password_hash VARCHAR(128) NOT NULL,
  nickname      VARCHAR(64),
  email         VARCHAR(128),
  mobile        VARCHAR(32),
  status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
  created_by VARCHAR(64), created_at TIMESTAMPTZ DEFAULT now(),
  updated_by VARCHAR(64), updated_at TIMESTAMPTZ DEFAULT now()
);
CREATE UNIQUE INDEX uk_lx_user ON lx_sys_user(tenant_id, username);

-- 统一资源树
CREATE TABLE lx_sys_resource (
  id            BIGINT PRIMARY KEY,
  parent_id     BIGINT       NOT NULL DEFAULT 0,
  resource_type VARCHAR(16)  NOT NULL,   -- DIR / MENU / BUTTON / API
  scope         VARCHAR(8)   NOT NULL,   -- P 平台专属 / T 租户可用
  resource_code VARCHAR(128) NOT NULL,
  resource_name VARCHAR(128) NOT NULL,
  perms         VARCHAR(128),
  route_path    VARCHAR(256),
  component     VARCHAR(256),
  icon          VARCHAR(64),
  sort_no       INT          NOT NULL DEFAULT 0,
  visible       BOOLEAN      NOT NULL DEFAULT TRUE,
  http_method   VARCHAR(16),
  api_pattern   VARCHAR(256),
  status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE'
);
CREATE UNIQUE INDEX uk_lx_resource_code ON lx_sys_resource(resource_code);
CREATE INDEX idx_lx_resource_parent ON lx_sys_resource(parent_id, sort_no);

-- 角色
CREATE TABLE lx_sys_role (
  id          BIGINT PRIMARY KEY,
  tenant_id   BIGINT      NOT NULL,
  role_code   VARCHAR(64) NOT NULL,
  role_name   VARCHAR(64) NOT NULL,
  data_scope  VARCHAR(16) NOT NULL DEFAULT 'SELF',   -- ALL/SELF/DEPT/CUSTOM
  protected   BOOLEAN     NOT NULL DEFAULT FALSE,
  status      VARCHAR(16) NOT NULL DEFAULT 'ACTIVE'
);
CREATE UNIQUE INDEX uk_lx_role ON lx_sys_role(tenant_id, role_code);

-- 角色-资源（主键显式定死）
CREATE TABLE lx_sys_role_resource (
  role_id     BIGINT NOT NULL,
  resource_id BIGINT NOT NULL,
  PRIMARY KEY (role_id, resource_id)
);

-- 用户-角色
CREATE TABLE lx_sys_user_role (
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  PRIMARY KEY (user_id, role_id)
);

-- 企业权限池
CREATE TABLE lx_sys_tenant_resource (
  tenant_id    BIGINT      NOT NULL,
  resource_id  BIGINT      NOT NULL,
  grant_source VARCHAR(16) NOT NULL DEFAULT 'MANUAL',  -- MANUAL / PACKAGE
  PRIMARY KEY (tenant_id, resource_id)
);
```

**设计说明**

- 删除为**物理删除**，最终 schema 不含 `del_flag`；唯一索引为普通唯一索引，记录物理删除后编码/用户名可立即复用。V5 迁移负责存量逻辑删除数据的物理清理与列移除。
- `lx_sys_role_resource` 主键明确为 `(role_id, resource_id)`。scoc-service 因不同环境主键构成不一致，所有 `ON CONFLICT` 只能省略列目标；新项目建表时定死，该问题不存在。
- `session_version` 是权限变更立即生效的**唯一手段**：任何权限改动 `+1`，旧 JWT 的 `tsv` 不匹配即失效。不能省。
- v0.1 **有权限池、无产品包**。权限池是运行时鉴权的上限来源；产品包只是"批量往池里灌数据"的一种手段，v1.0 再加。

### 2.5 统一资源树（决策 A）

`lx_sys_resource` 用一棵树同时承载 `DIR` / `MENU` / `BUTTON` / `API`。

| 维度         | 两套口径（scoc 现状）   | 一套口径（LucidX）   |
|------------|-----------------|----------------|
| 结构         | 菜单表管导航，接口权限另有一套 | 一棵树            |
| 新接业务域      | 要改两处            | 生成器一次产出整棵子树    |
| 产品包能力集     | 菜单 ID 集合        | 资源 ID 集合，天然含接口 |
| "有菜单无接口权限" | 线上可出现           | 结构上不可能         |

代价：`API` 行数量多于菜单行。缓解见 2.6 的写时展开。

### 2.6 授权写时展开（决策 B）

`lx_sys_role_resource` 不在运行时做父子继承，而是在**写入时**把子节点全部展开落表。

| 方案           | 运行时成本     | 差集预览          | 一致性风险                  |
|--------------|-----------|---------------|------------------------|
| 读时继承（只存父节点）  | 每次鉴权递归查父链 | 难             | 父节点新增子节点后，历史授权**静默扩权** |
| **写时展开（采用）** | 一次查询拿全量   | 简单，直接比对 ID 集合 | 授权是显式快照，不静默扩权          |

关键收益：避免"菜单加了个删除按钮，所有历史角色突然都能删数据"这类事故。代价是关系表行数放大 5~10 倍，单表百万行无压力。

### 2.7 鉴权链路

```text
前端登录 → lucidx-auth 签发 JWT
  claims: sub / tenant_id(tenantCode) / permissions[] / roles[] / tsv / act_by?
      ↓
lucidx-gateway 验签 + 黑名单校验 + 剥离客户端伪造的 X-Lx-* 头
      ↓
lucidx-system  TenantContextFilter 建 LxTenant
      ↓
@PreAuthorize("hasAuthority('system:user:create')")
      ↓
Service → MyBatis-Plus 拦截器追加 tenant_id
```

JWT 内嵌 `permissions`，运行时不查库（沿用已验证设计）。代价是权限变更必须靠 `session_version` 强制重新登录。

### 2.8 拦截器契约

```java
@Target({METHOD, TYPE})
public @interface TenantIgnore {
    Reason value();   // SELF_TABLE / GLOBAL_TABLE / CROSS_TENANT_QUERY
}
```

**双清单**

| 清单      | 位置                                  | 用途                                   |
|---------|-------------------------------------|--------------------------------------|
| 忽略表名    | `lucidx.tenant.ignore-tables`       | 喂给 `TenantLineHandler.ignoreTable()` |
| 显式跨租户查询 | `@TenantIgnore(CROSS_TENANT_QUERY)` | 标在 Mapper 方法上                        |

**启动期自检**（做成 `lucidx-test-support` 固定用例，不放在运行时）：

```
含 tenant_id 的表 ∩ ignore-tables ≠ ∅   → 失败
不含 tenant_id 的表 − ignore-tables = ∅ → 失败
```

避免"新增表忘配白名单"在线上炸成 `column tenant_id does not exist`。

### 2.9 从 scoc-service 迁移时修正的三个坑

| 坑                                              | scoc 现状          | LucidX 处置                         |
|------------------------------------------------|------------------|-----------------------------------|
| `@InterceptorIgnore(tenantLine="true")` 字符串硬编码 | 新增方法常忘加，平台视图返回空集 | 换 `@TenantIgnore` + ArchUnit 规则强制 |
| `scoc_role_menu` 主键不稳定                         | 不同环境构成不同         | 建表定死 `(role_id, resource_id)`     |
| 菜单与接口权限两套                                      | 线上可出现有菜单无接口权限    | 统一资源树                             |

---

## 3. Starter 契约与自动装配规范

### 3.1 目录布局（强制）

```text
lucidx-orm-spring-boot-starter/
├── pom.xml
└── src/main/
    ├── java/com/lucidx/common/orm/
    │   ├── autoconfigure/LxOrmAutoConfiguration.java
    │   ├── property/LxTenantProperties.java
    │   ├── tenant/{TenantLineHandler, TenantIgnore, IsolationStrategy}
    │   └── handler/LxMetaObjectHandler.java
    └── resources/META-INF/
        ├── spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
        └── additional-spring-configuration-metadata.json
```

**包名硬约束**：自动装配类必须在 `com.lucidx.common.{capability}.autoconfigure`，不得落在会被业务 `@ComponentScan` 扫到的包里。一旦被扫到，全部 `@Conditional*` 失效。

### 3.2 自动装配四条铁律

| 规则                                        | 理由                                         |
|-------------------------------------------|--------------------------------------------|
| 每个 `@Bean` 必带 `@ConditionalOnMissingBean` | 业务方要能覆盖。scoc 的 Knife4j 兼容问题根源就是原 Bean 不可替换 |
| 每个 starter 必带 `enabled` 开关                | 集成测试要能只装配一半                                |
| 必带 `@ConditionalOnClass` 守门               | 类路径缺依赖时跳过而非启动失败                            |
| 禁止 `@ComponentScan` 扫业务包                  | 会绕过所有 `@Conditional`                       |

```java
@AutoConfiguration
@ConditionalOnClass({MybatisPlusInterceptor.class, DataSource.class})
@ConditionalOnProperty(prefix = "lucidx.orm", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties(LxTenantProperties.class)
public class LxOrmAutoConfiguration {
    @Bean @ConditionalOnMissingBean
    public TenantLineHandler lxTenantLineHandler(LxTenantProperties props) { ... }

    @Bean @ConditionalOnMissingBean
    public MybatisPlusInterceptor lxMybatisPlusInterceptor(TenantLineHandler h) { ... }
}
```

### 3.3 配置属性规范

| 约定  | 说明                                                            |
|-----|---------------------------------------------------------------|
| 前缀  | `lucidx.{capability}`                                         |
| 默认值 | 写在字段上，**不在 yaml 里给**（否则 Nacos 刷新会覆盖代码兜底）                      |
| 元数据 | 每个 starter 提供 `additional-spring-configuration-metadata.json` |
| 敏感项 | 只允许 `${ENV_VAR:}`，配置仓不留明文                                     |
| 废弃  | 先标 `@DeprecatedConfigurationProperty`，确认无环境使用再删               |

### 3.4 v0.1 六个 starter 能力矩阵

| Starter           | 提供 Bean                                                                                    | 配置前缀                           | 必需条件                                       |
|-------------------|--------------------------------------------------------------------------------------------|--------------------------------|--------------------------------------------|
| `web`             | `GlobalExceptionHandler`、`R` 序列化、`TraceIdFilter`、`XssFilter`、校验分组                          | `lucidx.web`                   | 有 `spring-web`                             |
| `orm`             | `MybatisPlusInterceptor`、`TenantLineHandler`、`MetaObjectHandler`、默认 `RowIsolationStrategy` | `lucidx.orm` / `lucidx.tenant` | 有 `DataSource`                             |
| `resource-server` | `SecurityFilterChain`、`JwtAuthenticationConverter`、`TenantContextFilter`                   | `lucidx.security`              | 有 `spring-security-oauth2-resource-server` |
| `redis`           | `RedisTemplate`（Jackson + 租户 Key 前缀）、`RedissonClient`、分布式锁                                 | `lucidx.redis`                 | 有 `RedisConnectionFactory`                 |
| `logging`         | 结构化日志、`tenantCode`/`traceId` MDC、Logbook                                                   | `lucidx.logging`               | 无                                          |
| `gateway`         | 动态路由定位器、限流 KeyResolver（按 tenantId）、灰度过滤器                                                   | `lucidx.gateway`               | 有 `spring-cloud-gateway`                   |

**`TenantContextFilter` 归属**：放在 `resource-server`（方案 A）。理由：LucidX 的租户身份只有一个来源——JWT；南向 AK/SK 场景验签后同样归到同一 filter。放 `web` 会引出"两套上下文建法"。

### 3.5 四件套装配测试

每个 starter 4~6 个用例，覆盖：**缺少条件不装配 / 有条件装配 / 开关关闭不装配 / 可被覆盖**。

```java
@Test void 业务自定义Bean可覆盖默认实现() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(LxOrmAutoConfiguration.class))
        .withBean(TenantLineHandler.class, MyCustomHandler::new)
        .run(ctx -> assertThat(ctx).getBean(TenantLineHandler.class)
                                   .isInstanceOf(MyCustomHandler.class));
}
```

### 3.6 五个反面模式（明确禁止）

| #  | 反面模式                                  | scoc 现状                                                               | LucidX 处置                                 |
|----|---------------------------------------|-----------------------------------------------------------------------|-------------------------------------------|
| A1 | starter 传递带入其他 starter                | `gateway-starter` 一次带入 SCG + LB + Nacos Config + Actuator + 响应式 Redis | 全部 optional，业务显式声明                        |
| A2 | starter 里放业务实体/建表                     | 部分 starter 携带表结构假设                                                    | starter 不持有任何 `lx_*` 表                    |
| A3 | 自动装配类在业务可扫包                           | 需逐个排查                                                                 | 物理隔离到 `com.lucidx.common.*.autoconfigure` |
| A4 | `@Bean` 无 `@ConditionalOnMissingBean` | Knife4j 需继承覆写打补丁                                                      | 四件套测试校验                                   |
| A5 | 无条件装配                                 | 单跑某服务会启动失败                                                            | `@ConditionalOnClass` + `enabled` 双守门     |

### 3.7 BOM 收敛

`lucidx-bom` 分两段：外部依赖版本（Boot/Cloud/MP/…）与自有模块版本（全部锁 `${project.version}`）。下游只改 `lucidx.version` 一个属性。

---

## 4. 前端骨架与令牌体系

### 4.1 目录结构

```text
lucidx-fe/src/
├── api/                    # tenant.ts / user.ts / role.ts / resource.ts
├── components/
│   ├── ui/                 # LxButton LxInput LxSelect LxDialog LxDrawer LxSwitch
│   ├── data/               # LxDataTable LxPagination LxFilterBar
│   └── patterns/           # LxPageHeader LxStatCard LxEmptyState LxWorkbench
├── composables/            # useTable useDialog usePermission useDict
├── directives/             # v-perm
├── layouts/                # BasicLayout
├── router/                 # 静态 + 动态注册
├── stores/                 # auth / menu / appearance / dict
├── styles/tokens/          # primitive.scss → semantic.scss
├── views/
│   ├── login/
│   ├── system/{tenant,user,role,resource,dict}/
│   └── _template/
└── types/
```

### 4.2 设计令牌：两阶

| 阶 | 令牌                 | 使用者                     |
|---|--------------------|-------------------------|
| 1 | `--p-*`（primitive） | 只在 `semantic.scss` 内被引用 |
| 2 | `--c-*`（semantic）  | 组件与页面**唯一**允许引用的层       |

scoc-service 有三阶（多一个 `legacy-bridge.scss` 映射 187 个存量页面的 `--scoc-*`）。LucidX 无存量页面，**不做第三阶**——省掉的不只是文件，而是"新代码该用哪套令牌"的长期困惑。

### 4.3 组件分层（ESLint 强制）

| 层           | 可 import                     | 禁止 import                |
|-------------|------------------------------|--------------------------|
| `ui/`       | vue、reka-ui、lucide、styles    | api、stores、data、patterns |
| `data/`     | ui、composables               | api、stores               |
| `patterns/` | ui、data                      | api、stores               |
| `views/`    | 以上全部 + api + stores + router | —                        |

用 `eslint-plugin-boundaries` 固化。价值：`LxDataTable` 永远不会长出"自己去请求数据"的能力，生成器产出的页面才能稳定复用。

### 4.4 动态导航注册

```text
登录成功
  → GET /system/resource/nav   （后端按 JWT 权限过滤，只返回 DIR + MENU 且 visible=true）
  → menuStore.set(navTree)
  → router.addRoute() 逐条注册（具体路由先注册，catch-all 404 静态放最后）
  → 侧栏由 menuStore 渲染
```

| 细节                           | 不这么做的后果          |
|------------------------------|------------------|
| 动态路由必须在 catch-all 之前注册       | 刷新页面直接 404       |
| 路由 `name` 用 `resource_code`  | 改名即断链            |
| 刷新后从缓存重建路由，缓存失效先拉取再 `next()` | 守卫忘 `await`，页面白屏 |

### 4.5 权限控制三保险

```vue
<LxButton v-perm="'system:user:create'">新建</LxButton>
```

| 层   | 手段                                       | 定位       |
|-----|------------------------------------------|----------|
| 元素级 | `v-perm` 指令，无权限 `remove()` 而非 `disabled` | 体验       |
| 路由级 | `meta.perm` + 全局守卫                       | 体验       |
| 接口级 | 后端 `@PreAuthorize`                       | **唯一防线** |

前端权限只负责"不让用户点到注定 403 的按钮"，**不承担安全职责**。此条须写入 README。

### 4.6 请求层

| 场景              | 处理                                                              |
|-----------------|-----------------------------------------------------------------|
| `401`           | 清 token → 记 `redirect` → 跳登录；**并发 401 只刷新一次**（单飞 Promise），失败才登出 |
| `403`           | toast，不跳转                                                       |
| `409`           | 交给业务层（乐观锁/唯一键冲突）                                                |
| `R.code != 0`   | 拦截器统一 reject，页面不写 `if (res.code === 200)`                       |
| `tsv` 失效 / 租户停用 | 返回特定 code，提示"权限已变更，请重新登录"                                       |

单飞刷新是必需项：`session_version` 机制会让权限变更后所有在途请求同时 401，没有单飞会打出一串"刷新令牌已被撤销"的雪崩错误。

### 4.7 Pinia store 边界

| store        | 存什么                                     | 不做什么   |
|--------------|-----------------------------------------|--------|
| `auth`       | token、profile、permissions、roles、当前/代入租户 | 不发业务请求 |
| `menu`       | 导航树、已注册路由名单                             | 不做权限判断 |
| `appearance` | theme / density / motion，写 `data-*`     | 不碰业务   |
| `dict`       | 字典缓存（带 TTL）                             | 不做分页查询 |

统一约定：**store 只调 `api/`，不直接 `axios`**。

### 4.8 生成器产出的"四件套"

| 文件                               | 内容                                                                              |
|----------------------------------|---------------------------------------------------------------------------------|
| `index.vue`                      | `LxPageHeader` + `LxFilterBar` + `LxDataTable` + `LxPagination`，由 `useTable` 驱动 |
| `components/XxxFormDialog.vue`   | 新建/编辑弹窗，字段由资源元数据 + `async-validator` 规则生成                                       |
| `components/XxxDetailDrawer.vue` | 详情抽屉                                                                            |
| `api/xxx.ts` + `types/xxx.ts`    | 请求函数与 TS 类型                                                                     |

### 4.9 依赖精简

| 类别    | v0.1 保留                                       | 推迟 v0.2+                                                          |
|-------|-----------------------------------------------|-------------------------------------------------------------------|
| 核心    | vue 3.5、vue-router 5、pinia 3 + persistedstate | —                                                                 |
| UI    | reka-ui 2.10、lucide-vue-next、sass             | —                                                                 |
| 数据    | @tanstack/vue-table 8、vue-virtual             | —                                                                 |
| 请求/校验 | axios、async-validator、dompurify               | —                                                                 |
| 图表    | echarts 6                                     | —                                                                 |
| 动效    | motion 13                                     | —                                                                 |
| 工具    | nprogress                                     | —                                                                 |
| BPMN  | —                                             | bpmn-js、properties-panel、camunda-moddle                           |
| 编辑器   | —                                             | codemirror 6 全家桶                                                  |
| 画布/3D | —                                             | @xyflow/vue、three                                                 |
| 文档    | —                                             | docx-preview、wangeditor、marked、xlsx、node-forge、vue-draggable-plus |

净减少 19 个运行时依赖。

### 4.10 质量门禁

```json
"gates": "npm run type-check && npm run lint && npm run test:unit && npm run build && npm run test:e2e"
```

| 门禁   | 工具                | scoc 现状 | LucidX             |
|------|-------------------|---------|--------------------|
| 类型   | `vue-tsc --build` | 有       | 保留                 |
| 静态检查 | oxlint + ESLint   | 有       | 保留 + boundaries 规则 |
| 格式   | prettier          | 有       | 保留                 |
| 单测   | **Vitest**        | **无**   | **新增**             |
| E2E  | Playwright        | 有脚本非门禁  | 升级为门禁（5 条主链路）      |
| 视觉巡检 | 自研 audit          | 有       | 保留                 |

---

## 5. 代码生成器设计

### 5.1 双入口单内核

```text
lucidx-codegen/
├── core/   # 元数据读取 + 类型映射 + 模板渲染（唯一实现）
├── cli/    # picocli
└── web/    # 薄壳，复用 core
```

```bash
lucidx gen --module demo --table lx_demo_order \
           --name Order --name-cn 订单 \
           --perms-prefix demo:order \
           --dry-run
```

`--dry-run` + 预览 diff 是必需项：生成器一旦不可预览，没人敢在有业务代码的仓库里跑第二次。

### 5.2 输入：两份元数据

| 来源                      | 内容                            | 维护者 |
|-------------------------|-------------------------------|-----|
| `information_schema`    | 列名、类型、可空、默认值、注释、主键、索引         | DDL |
| `.lucidx/{module}.yaml` | 控件类型、校验规则、字典引用、列表展示、排序、资源编码前缀 | 开发者 |

以 `information_schema` 为唯一事实源，**不做实体类反推**——反推会漏掉 `NOT NULL`、默认值、注释这些真正影响校验规则的信息。

### 5.3 类型映射

| PG            | Java             | TS                        | 控件                                |
|---------------|------------------|---------------------------|-----------------------------------|
| `bigint`      | `Long`           | `number`                  | —                                 |
| `int`         | `Integer`        | `number`                  | `LxInputNumber`                   |
| `varchar(n)`  | `String`         | `string`                  | n>255 → `LxTextarea`，否则 `LxInput` |
| `text`        | `String`         | `string`                  | `LxTextarea`                      |
| `boolean`     | `Boolean`        | `boolean`                 | `LxSwitch`                        |
| `numeric`     | `BigDecimal`     | `number`                  | `LxInputNumber`                   |
| `timestamptz` | `OffsetDateTime` | `string`                  | `LxDatePicker`                    |
| `jsonb`       | `String`         | `Record<string, unknown>` | 编辑器（v0.2）                         |
| 字典列           | `String`         | `string`                  | `LxSelect`                        |

**强制规则**：Entity 与 DataObject 同名字段类型必须完全一致（`Integer` 不能写成 `int`）。不一致会在 `BeanUtils.copyProperties` 时静默丢值。生成器按同一张映射表产出两边；`EntityDataObjectConsistencyTest` 作为兜底。

### 5.4 产出物（27 个文件）

**后端 14**

```text
com.lucidx.demo/
├── adapter/web/DemoOrderController.java
├── app/
│   ├── dto/{DemoOrderCreateCmd, DemoOrderUpdateCmd, DemoOrderPageQuery}.java
│   ├── vo/{DemoOrderVO, DemoOrderDetailVO}.java
│   ├── assembler/DemoOrderAssembler.java
│   └── service/{DemoOrderCommandService, DemoOrderQueryService} + impl/（4）
├── domain/
│   ├── model/entity/DemoOrder.java
│   └── gateway/DemoOrderGateway.java
└── infrastructure/
    ├── dataobject/DemoOrderDO.java
    ├── gateway/impl/DemoOrderGatewayImpl.java
    ├── mapper/{DemoOrderMapper.java, DemoOrderMapper.xml}
```

**前端 6**

```text
views/demo/order/index.vue
views/demo/order/components/{OrderFormDialog.vue, OrderDetailDrawer.vue}
views/demo/order/__tests__/index.spec.ts
api/demoOrder.ts
types/demoOrder.ts
```

**SQL 2**

```text
db/migration/V{n}__demo_order.sql            # 建表
db/seed/R__demo_order_resource.sql           # 资源树种子（可重复执行）
```

**测试 1**

```text
DemoOrderTenantIsolationTest.java            # 隔离三断言，见 6.2
```

**附加 4**：`_template/` 占位说明文件。

### 5.5 资源种子：以资源树为唯一事实源

固定产出 **1 DIR + 1 MENU + 4 BUTTON + 5 API = 11 行**：

| resource_type | resource_code           | perms               | api_pattern               |
|---------------|-------------------------|---------------------|---------------------------|
| DIR           | `demo`                  | —                   | —                         |
| MENU          | `demo:order:list`       | `demo:order:list`   | —                         |
| BUTTON        | `demo:order:create`     | `demo:order:create` | —                         |
| BUTTON        | `demo:order:update`     | `demo:order:update` | —                         |
| BUTTON        | `demo:order:delete`     | `demo:order:delete` | —                         |
| BUTTON        | `demo:order:export`     | `demo:order:export` | —                         |
| API           | `demo:order:api:list`   | `demo:order:list`   | `GET /demo/order/page`    |
| API           | `demo:order:api:get`    | `demo:order:list`   | `GET /demo/order/{id}`    |
| API           | `demo:order:api:create` | `demo:order:create` | `POST /demo/order`        |
| API           | `demo:order:api:update` | `demo:order:update` | `PUT /demo/order`         |
| API           | `demo:order:api:delete` | `demo:order:delete` | `DELETE /demo/order/{id}` |

`Controller` 的 `@PreAuthorize` **不由人手写**，从这张表反查生成。按钮权限与接口权限共用同一个 `perms` 字符串，结构上不可能对不上。

### 5.6 幂等生成（A/B/C 三分）

| 类别        | 判定                                    | 重复执行行为             |
|-----------|---------------------------------------|--------------------|
| **A 骨架**  | 首行含 `// @generated by lucidx-codegen` | 默认覆盖（`--keep` 可保留） |
| **B 扩展点** | 名字含 `Ext`                             | 仅不存在时创建，**永不覆盖**   |
| **C 一次性** | 位于 `db/migration`、`db/seed`           | 仅不存在时创建，之后归版本控制    |

```java
// @generated by lucidx-codegen v0.1.0 on 2026-12-14
// 手写业务逻辑请写到 DemoOrderExtService，本文件会被重新生成覆盖
```

扩展点接入方式：

```java
@Override
public Long create(DemoOrderCreateCmd cmd) {
    extService.beforeCreate(cmd);        // 手写钩子，默认空实现
    Long id = gateway.save(...);
    extService.afterCreate(id, cmd);
    return id;
}
```

这样"重新生成"与"手写业务"永不冲突，也不需要占位注释或正则合并。

### 5.7 验收标准（路径 C 第 3 步硬门槛）

不改一行生成代码，必须全部通过：

| # | 验收项                                     | 手段                     |
|---|-----------------------------------------|------------------------|
| 1 | 前端列表能查到数据                               | Playwright             |
| 2 | 新建/编辑/删除/导出可用                           | Playwright             |
| 3 | 租户 A 建的数据，租户 B 登录后看不到                   | Playwright + SQL 断言    |
| 4 | 无 `demo:order:create` 的用户看不到按钮；直调接口 403 | Playwright + REST      |
| 5 | 写操作写入审计表                                | SQL 断言                 |
| 6 | **重新执行 `gen` 不产生 diff**                 | `git diff --exit-code` |
| 7 | 全新分支 30 分钟内可复现全部                        | CI                     |

第 6 项决定这个生成器能否长期使用。第 7 项是"快速开发"的度量：**人工写一个业务域（前后端 + 建表 + 资源种子）按 2 人日估算，生成器应压到 0.5 小时以内**。

### 5.8 生成器边界（明确不做）

| 不做                 | 原因     | 谁来做                |
|--------------------|--------|--------------------|
| 复杂多表关联查询           | 模板无法表达 | 手写 Mapper XML      |
| 跨服务事务/补偿           | 非脚手架职责 | 本地消息表 + 幂等（v0.3）   |
| 审批流绑定              | 需业务语义  | Flowable（v0.2）     |
| 数据权限规则             | 每域策略不同 | `@DataScope`（v0.3） |
| 前端复杂交互（树表、拖拽、批量编辑） | 模板膨胀失控 | 基于产物二次开发           |

---

## 6. 测试与 CI 门禁

### 6.1 测试金字塔

| 层          | 手段                          | 比例 |
|------------|-----------------------------|----|
| 单元         | JUnit 5 + AssertJ + Mockito | 70 |
| Starter 装配 | `ApplicationContextRunner`  | 10 |
| 架构守护       | ArchUnit                    | 10 |
| 集成         | Testcontainers PostgreSQL   | 10 |
| E2E        | Playwright（5 条主链路）          | —  |

### 6.2 后端四类必写测试

**① 单元测试只测 `domain/`**。`adapter/`、`infrastructure/` 单测价值极低——要么是转发、要么依赖真实 SQL，mock 出来的断言没有意义。

**② Starter 四件套**（见 3.5）。

**③ ArchUnit 架构守护**

```java
@ArchTest
static final ArchRule 分层单向 =
    layeredArchitecture().consideringOnlyDependenciesInLayers()
        .layer("Adapter").definedBy("..adapter..")
        .layer("App").definedBy("..app..")
        .layer("Domain").definedBy("..domain..")
        .layer("Infra").definedBy("..infrastructure..")
        .whereLayer("Adapter").mayNotBeAccessedByAnyLayer()
        .whereLayer("App").mayOnlyBeAccessedByLayers("Adapter")
        .whereLayer("Infrastructure").mayOnlyBeAccessedByLayers("App", "Domain");

@ArchTest
static final ArchRule 跨租户查询必须标注 =
    methods().that().areDeclaredInClassesThat().haveSimpleNameEndingWith("Mapper")
        .and().haveNameMatching("(listByTenant|selectAllCrossTenant|countCrossTenant).*")
        .should().beAnnotatedWith(TenantIgnore.class);
```

第二条直接对应 2.9 要修的坑：平台视图查询忘加注解会返回空集，而这类 bug 在单租户场景下完全正常，功能测试极难发现。

**④ 多租户隔离三断言**（生成器为每个域产出）

```java
@Test void 租户A写入的数据_租户B查询为空()
@Test void 平台全租户视图_能看到所有租户数据()
@Test void 跨租户写操作_必须落到当前租户()
```

第三条是重点：只测前两条会漏掉"读隔离正确但写串了"这类更严重的问题。

### 6.3 前端三层

| 层   | 工具                | 覆盖                   |
|-----|-------------------|----------------------|
| 单元  | Vitest（新增）        | `composables/`、`ui/` |
| 类型  | `vue-tsc --build` | 全量                   |
| E2E | Playwright        | 5 条主链路               |

**5 条主链路**

1. 登录 → 工作台 → 侧栏按权限渲染
2. 建租户 → 建角色 → 分配资源 → 建用户 → 换该用户登录验证可见性
3. 生成域 CRUD：列表/新建/编辑/删除/导出
4. 双租户数据隔离：A 建、B 看不到
5. 无权限用户：按钮不可见 + 直调接口 403

### 6.4 三条禁止 mock 的红线

| 禁止 mock                      | 原因                                             |
|------------------------------|------------------------------------------------|
| 多租户拦截器                       | mock 掉等于不测隔离，而隔离正是最易出错处                        |
| `JwtAuthenticationConverter` | 权限链路的唯一转换点，mock 掉无法发现"JWT 有权限但 authorities 为空" |
| `LocalDateTime.now()`        | 用注入的 `Clock`，否则时间逻辑测试必然 flaky                  |

### 6.5 CI 流水线（GitHub Actions）

```yaml
jobs:
  backend:
    - mvn -T 1C -B verify          # 单测 + ArchUnit + Testcontainers
  frontend:
    - npm ci
    - npm run type-check
    - npm run lint
    - npm run test:unit            # Vitest
    - npm run build
  e2e:
    - docker compose up -d postgres redis nacos
    - 启动 gateway / auth / system
    - npx playwright test
  codegen-drift:
    - lucidx gen --module demo --table lx_demo_order ... --dry-run
    - git diff --exit-code         # 生成器漂移检测
```

**`codegen-drift` 是 LucidX 特有门禁**：任何改动改了生成器产出却没同步模板，CI 立即失败。没有这道门禁，模板与真实代码会在三个月内彻底分叉——这是所有代码生成器项目的共同结局。

`e2e` 依赖 `backend` 与 `frontend` 均绿；四 job 全绿才允许 merge。

### 6.6 覆盖率：不设全量门禁

| 范围                           | 门禁            | 理由         |
|------------------------------|---------------|------------|
| `lucidx-common/*`            | 行覆盖 ≥ 70%     | 被全部模块复用    |
| `domain/`                    | 行覆盖 ≥ 70%     | 纯逻辑，性价比最高  |
| `adapter/`、`infrastructure/` | **不设**        | 由集成与 E2E 兜 |
| 新增/改动代码                      | diff 覆盖 ≥ 60% | 防"只加代码不测"  |

全量覆盖率门禁会逼出大量无断言的垃圾测试。

### 6.7 分支与发布

| 项     | 约定                                            |
|-------|-----------------------------------------------|
| 分支    | trunk-based，短分支 < 2 天，PR 必须 CI 全绿             |
| 版本    | `0.1.0-SNAPSHOT` 开发，发版打 tag `v0.1.0`          |
| 发布物   | BOM + 全部 starter 到私仓                          |
| 下游升级  | 只改 `lucidx.version`                           |
| 破坏性变更 | starter 删/改 Bean 签名必须升 minor，CHANGELOG 标注迁移步骤 |

---

## 7. v0.1 实施阶段

| 阶段            | 内容                                                              | 完成标志                                          |
|---------------|-----------------------------------------------------------------|-----------------------------------------------|
| S1 骨架         | parent + BOM + 3 个 common 模块 + Enforcer 规则                      | `mvn verify` 通过，规则能拦住违规依赖                     |
| S2 六个 starter | web / orm / resource-server / redis / logging / gateway，各带四件套测试 | 每个 starter 独立可跑，`ApplicationContextRunner` 全绿 |
| S3 认证与系统服务    | gateway + auth + system（租户/用户/角色/资源 4 域）                        | 能登录、能切租户、能分配权限                                |
| S4 前端骨架       | 登录 / 租户 / 用户 / 角色 / 资源 5 页 + `Lx*` 组件 + `--c-*` 令牌              | 端到端闭环，5 条 E2E 中前 2 条通过                        |
| S5 代码生成器      | core + cli + web，模板落地                                           | 生成 demo 域，7 条验收全过                             |
| S6 门禁         | CI 四 job + Vitest + 覆盖率                                         | PR 门禁生效                                       |

S1~S4 是"能用的平台"，S5 是"能快速开发的平台"，S6 是"能长期维护的平台"。**若资源受限必须取舍，S5 优先于 S6**——没有生成器这个框架没有存在理由。

---

## 8. v1.0 之后（暂不做，避免范围蔓延）

| 能力                                                       | 版本   | 说明                          |
|----------------------------------------------------------|------|-----------------------------|
| 产品包 / 订阅 / 换订快照                                          | v1.0 | 第 8~11 张表；权限池已有，产品包只是批量灌数据  |
| 租户自助开通                                                   | v1.0 | 建库/建 schema/初始化管理员编排        |
| `audit` / `minio` / `kafka` / `job` / `flowable` starter | v0.2 | 按业务需要回迁                     |
| `openapi`（南向 AK/SK）/ `idempotent` / `datascope`          | v0.3 | —                           |
| 数据权限表达式引擎                                                | v0.3 | 配合 `lx_sys_role.data_scope` |
| 本地消息表 + 幂等                                               | v0.3 | 替代分布式事务                     |
| schema / db 级隔离                                          | 待需求  | SPI 已预留                     |
| 国际化（vue-i18n）                                            | 待需求  | 多语言租户出现时                    |

---

## 9. 风险与缓解

| 风险                                                  | 影响      | 缓解                                                             |
|-----------------------------------------------------|---------|----------------------------------------------------------------|
| 生成器模板与实际代码分叉                                        | 生成器失效   | `codegen-drift` CI 门禁（6.5）                                     |
| 统一资源树导致资源行数膨胀                                       | 导航查询慢   | 导航查询只取 `DIR`+`MENU`；API 行按模块挂在 DIR 下；索引 `(parent_id, sort_no)` |
| 写时展开导致关系表行数放大 5~10 倍                                | 存储与写入变慢 | 单表百万行量级无压力；批量 `INSERT ... ON CONFLICT DO NOTHING`              |
| `session_version` 机制导致权限变更需重登                       | 用户体验    | 前端单飞刷新 + 明确提示"权限已变更"（4.6）                                      |
| JDK 21 + Spring Boot 3.5 + Nacos 3.2.4 组合未在 scoc 验证 | 启动异常    | S1 阶段先跑通一次完整启动再往下；版本冲突按 4.1 陷阱表处置                              |
| 生成器验收未达 30 分钟目标                                     | 框架价值不成立 | S5 结束即评估；不达标则回退为"模板 + 人工填空"                                    |

---

## 10. 与 scoc-service 的资产映射

| scoc-service 资产                                            | LucidX 处置                                                     |
|------------------------------------------------------------|---------------------------------------------------------------|
| `TenantContextFilter` / `ScocTenantLineHandler`            | 迁移 → `lucidx-tenant-spi` + `lucidx-orm-starter`，并修正 filter 顺序 |
| 菜单/产品包/订阅/权限池/角色表结构                                        | 中段迁移 → `lx_sys_*`，菜单与接口权限合并为资源树                               |
| `Scoc*Controller`（19 个）                                    | 仅迁 IAM、RBAC、syscfg，其余剥离                                       |
| 多租户 SaaS 运维治理（诊断/快照/回滚）                                    | 迁移（差异化资产），v1.0 随产品包一起                                         |
| rsyslog / panalog / kafka-receiver / 定向 / APN / SIM / pcap | **不迁移**                                                       |
| Agent 平台 6 模块                                              | **不迁移**（D7：独立性过强，另仓承载）                                        |
| `--c-*` 设计令牌 + `Scoc*` 组件                                  | 重命名为 `Lx*`，去掉 legacy-bridge 阶                                 |
| 前端 audit 脚本（routes/contrast/states/shots）                  | 迁移保留                                                          |

---

## 附录 A：本文档与其他文档的关系

| 文档                                       | 作用                                      |
|------------------------------------------|-----------------------------------------|
| `2026-12-14-LucidX-tech-stack-design.md` | 技术栈基线：版本矩阵、CVE 覆盖、选型对比、升级陷阱             |
| 本文档                                      | 架构设计：模块拓扑、多租户与权限、Starter 规范、前端、生成器、测试门禁 |
| 下一步：实施计划                                 | 把第 7 节六个阶段拆成可执行任务                       |
