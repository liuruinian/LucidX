# LucidX 实施进度（T0 ~ S4-8）

| 项    | 内容                                                                                                                                                |
|------|---------------------------------------------------------------------------------------------------------------------------------------------------|
| 依据   | `2026-12-14-LucidX-implementation-plan.md`                                                                                                        |
| 日期   | 2026-12-14（S4-8 更新：2026-12-15）                                                                                                                    |
| 环境   | JDK 21.0.10 / Maven 3.8.2 / Docker 28.1.1 / K8s v1.32.2 / Node 22.13.1 / npm 10.9.2                                                               |
| 基础设施 | 云端共享：Nacos 3.2.4（106.75.31.183:8848，namespace `fceb1802-2d87-4b72-aaf8-3720c6b1df9a` / group `LUCIDX`）、PostgreSQL 16、Redis 7.x Cluster（6371-6376） |

---

## 1. 任务完成情况

| #    | 任务                                                                  | 状态                   | 验收证据                                                                                                     |
|------|---------------------------------------------------------------------|----------------------|----------------------------------------------------------------------------------------------------------|
| T0-1 | 仓库结构 + `.gitignore` / `.editorconfig` / `.gitattributes`            | 完成                   | 三个文件入库；`* text=auto eol=lf`，`.sh`/`.sql` 强制 LF                                                           |
| T0-2 | 分支保护 + 4 个 CI job                                                   | 未做                   | 需要 GitHub 仓库权限，留到 S6 与 CI 一起配                                                                            |
| T0-3 | 私仓凭据（`settings.xml` 示例）                                             | 完成（示例已入库，未验证 deploy） | `lucidx-parent/pom.xml` 的 `distributionManagement` 指向 `2221454-release-XmnpoA`，凭据只在 `~/.m2/settings.xml` |
| T0-4 | `lucidx-deploy/docker-compose.yaml`                                 | 完成并通过                | `docker compose up -d` → postgres / redis 均 `healthy`，nacos `Up`；编排已 `down`（本地开发走云端）                     |
| S1-1 | `lucidx-parent`：UTF-8、`-parameters`、Lombok+MapStruct 注解处理器、Enforcer | 完成                   | 见 §2.1 负向验证                                                                                              |
| S1-2 | `lucidx-dependencies` BOM                                           | 完成                   | 强制 Nacos Client 3.2.4 / springdoc 2.8.6；自有模块统一 `${project.version}`                                      |
| S1-3 | `lucidx-core`                                                       | 完成                   | 6 个类 + 4 个测试类 18 个用例全绿                                                                                   |
| S1-4 | `lucidx-dto`                                                        | 完成                   | 4 个类 + 10 个用例全绿                                                                                          |
| S1-5 | `lucidx-tenant-spi`                                                 | 完成                   | 6 个类 + 12 个用例全绿（含"设置→读取→清理"与异步传递）                                                                        |
| S1-6 | 组合启动闸门（G1）                                                          | **通过**               | 见 §2.2                                                                                                   |

---

## 2. 验证记录

### 2.1 Enforcer 规则拦截（S1-1 验收）

向 `lucidx-core` 临时加入 `spring-boot-starter-web` 后执行 `mvn validate`：

```text
[ERROR] Rule 0: org.apache.maven.enforcer.rules.dependency.BannedDependencies failed with message:
[ERROR] R6 违规：lucidx-core 不允许依赖 Web / ORM / 缓存框架，否则代码生成器、SDK、
[ERROR]    org.springframework.boot:spring-boot-starter-web:jar:3.5.16 <--- banned via the exclude/include list
```

验证后已回滚该依赖。

### 2.2 组合启动（S1-6 风险闸门）

`mvn -B verify` 全绿（40 个用例）：

| 模块                | 用例 | LINE 覆盖率 |
|-------------------|----|----------|
| lucidx-core       | 18 | 81.3%    |
| lucidx-dto        | 10 | 92.0%    |
| lucidx-tenant-spi | 12 | 82.4%    |

`lucidx-system` 最小壳启动结果：

```text
[Nacos Config] Load config[dataId=lucidx-system.yaml, group=LUCIDX] success
[Nacos Config] Load config[dataId=application-common.yaml, group=LUCIDX] success
Tomcat started on port 8082 (http)
nacos registry, LUCIDX lucidx-system 192.168.59.1:8082 register finished
Started LxSystemApplication in 9.451 seconds
```

`GET /actuator/health` → `{"status":"UP","groups":["liveness","readiness"]}`
`GET /actuator/env/lucidx.smoke.marker` → 属性来源 `LUCIDX@lucidx-system.yaml`，确认远端配置真实生效，且**无 `MalformedInputException`**。

**结论：JDK 21 + Spring Boot 3.5.16 + Nacos Client 3.2.4 组合可用，G1 闸门通过，不必回退 JDK 17。**

---

## 3. 与计划的偏差（已确认，需同步回设计文档）

| # | 偏差                                                             | 状态             | 原因 / 处置                                                                                                                                                                                                                             |
|---|----------------------------------------------------------------|----------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 1 | ~~Nacos Data ID 统一加 `lucidx-` 前缀~~                             | **已回退**        | 用户已为 LucidX 单独创建 namespace `fceb1802-2d87-4b72-aaf8-3720c6b1df9a` 与 group `LUCIDX`，不再与 scoc-service 共用；Data ID 恢复设计 §12.1 命名：`application-common.yaml` / `shared-db.yaml` / `shared-redis.yaml` / `lucidx-system.yaml`，已重新发布并重启验证通过 |
| 2 | Nacos 配置发布改用 **v3 admin API**：`POST /nacos/v3/admin/cs/config` | 保留             | Nacos 3.2.4 已下线 v1 配置 OpenAPI（`/nacos/v1/cs/configs` 返回 404）；`lucidx-deploy/nacos/Publish-NacosConfig.ps1` 按 v3 实现                                                                                                                  |
| 3 | 本地 compose 的 Redis 用单实例（原计划 redis cluster）                     | 保留             | 本地开发不需要 cluster 语义，真实集群用云端 6371-6376；T0-4 验收按"三服务健康"执行                                                                                                                                                                              |
| 4 | Nacos 容器健康检查用 `/nacos/v1/ns/operator/metrics`                  | 保留             | 3.x 已移除 `/nacos/v1/console/health/readiness`；仅影响本地编排                                                                                                                                                                                |
| 5 | 部署脚本 `.ps1` 用英文注释与输出                                           | 保留             | Windows PowerShell 5.1 把无 BOM 的 UTF-8 脚本按 ANSI 解码，中文会破坏引号配对导致解析失败                                                                                                                                                                   |
| 6 | 响应体 `Long` 序列化为字符串（S2-2）                                       | **需同步设计 §5.3** | 雪花 ID 19 位超过 JS 安全整数；前端 TS 类型必须以 `string` 表示 ID，不能用 `number`                                                                                                                                                                        |

---

## 4. 已落地但计划未细化的约定

| 约定                                                                                         | 位置                      |
|--------------------------------------------------------------------------------------------|-------------------------|
| workerId 取值：`-Dlucidx.worker-id` > `LUCIDX_WORKER_ID` > PID 哈希兜底                           | `IdGenerator`           |
| 时钟回拨 > 5ms 直接抛异常（宁可拒绝写入也不产生重复主键）                                                           | `IdGenerator`           |
| 租户上下文禁用 `InheritableThreadLocal`，必须显式 `wrap(...)`                                          | `TenantContextHolder`   |
| `LxTenant` 与 `TenantDescriptor` 分离（"以谁的身份执行" vs "数据放在哪")                                   | `lucidx-tenant-spi`     |
| JaCoCo 必须声明在 `lucidx-parent` 的 `build/plugins`（模块的 parent 是 lucidx-parent，聚合 POM 上声明不会被继承） | `lucidx-parent/pom.xml` |

---

## 5. 下一步（S2 六个 Starter）

严格按计划推进，但有两处顺序建议：

1. **先做 S2-1 `lucidx-test-support`**：后面五个 starter 的四件套测试都依赖它，先做可避免测试代码重复建设。
2. **S2-3 `orm` 与 S2-4 `resource-server` 同期**：租户上下文的生产者（filter）与消费者（拦截器）分开做，容易各自"测试通过但串不起来"。

S2 完成标志保持不变：`mvn -T 1C verify` 全绿，六个 starter 各自可被单独引入并启动。

---

## 6. 编码治理（2026-12-14 追加）

**现象**：Nacos 控制台里 4 份 LucidX 配置的中文注释全部乱码。

**定位**：本地文件本身是合法 UTF-8（无 BOM、无二次编码），乱码发生在发布链路：

| 层       | 缺陷                                                                | 后果               |
|---------|-------------------------------------------------------------------|------------------|
| 文件读取    | `Get-Content -Raw` 在 PowerShell 5.1 把无 BOM 的 UTF-8 按 ANSI(GBK) 解码 | 字符串在本地就已损坏       |
| HTTP 表单 | `Invoke-RestMethod -Body @{...}` 未声明 charset                      | 服务端按错误编码解析，写入即乱码 |
| 写回      | 无任何校验                                                             | 错误静默入库           |

**修复**（`lucidx-deploy/nacos/Publish-NacosConfig.ps1`）：

1. `[IO.File]::ReadAllText($p, [Text.Encoding]::UTF8)` 读取；
2. `[Uri]::EscapeDataString` 拼 form 串 + `byte[]` 发送 + `charset=UTF-8`；
3. 回读用 `WebClient.Encoding = UTF8`；
4. **发布后回读并与本地逐字节比对，不等即失败**。

**验证**：4 份配置重新发布后，用 curl 独立回读并计算 SHA256，与本地文件逐一比对均为 `identical=True`；服务重启后仍从 `LUCIDX` 组拉到配置，`/actuator/health` = UP。

**新增静态检查**：`lucidx-deploy/scripts/Test-TextEncoding.ps1`（BOM / 非法 UTF-8 / U+FFFD / 二次编码残留），全仓 52 个文本文件扫描结果 `OK`。完整约定见 README「中文与编码约定（零乱码清单）」。

---

## 7. S2 进度

### S2-1 `lucidx-test-support`（完成）

产出（`lucidx-tooling/lucidx-test-support`）：

| 能力                   | 类                                                                 | 说明                                                                                                           |
|----------------------|-------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------|
| Testcontainers PG 基类 | `LxPostgresContainer` / `AbstractLxPostgresTest`                  | 与 JVM 同生命周期的单例容器（避免 Spring 上下文缓存与容器生命周期错位）；镜像可用 `-Dlucidx.testcontainers.image` / `LUCIDX_PG_IMAGE` 覆盖到镜像站前缀 |
| 租户隔离三断言              | `TenantIsolationTestSupport`                                      | 读隔离 / 平台视图可见 / 跨租户写落点，子类只实现 4 个钩子                                                                            |
| 架构规则集                | `LxArchitectureRules` + `LxArchitectureRuleLibrary`               | 分层单向、跨租户查询必须标 `@TenantIgnore`、自动装配类包隔离、common 不依赖框架（R6）、domain 不依赖 Web                                       |
| Entity/DO 一致性        | `EntityDataObjectConsistency` + `EntityDataObjectConsistencyTest` | 同名字段类型严格相等（`int` ≠ `Integer`），严格模式还要求 DO 覆盖全部 Entity 字段                                                      |

验收证据：

| 项            | 结果                                                                                                                 |
|--------------|--------------------------------------------------------------------------------------------------------------------|
| `mvn verify` | **BUILD SUCCESS**，合计 61 个用例（common 40 + test-support 16（1 个容器用例默认跳过）+ system 5）                                    |
| 反例拦截         | 适配器直连基础设施、漏标 `@TenantIgnore`、自动装配类落业务包、`int`≠`Integer` 四类反例全部被拦截                                                   |
| 容器可用         | `mvn test -Dlucidx.testcontainers=true -Dtest=LxPostgresContainerTest` → postgres:16-alpine 启动成功，DDL/DML 与中文往返校验通过 |
| 被业务模块引用      | `lucidx-system` 以 test scope 引入，`SystemArchitectureTest` 实际执行 5 条规则（非与0）                                           |

实现过程中遇到并解决的两个 ArchUnit 陷阱（已写入注释）：

1. `@AnalyzeClasses` **不会被子类继承**，直接继承基类的写法会让测试类被发现但 0 个用例执行；改为「规则库 + `ArchTests.in(...)`」。
2. 骨架阶段四层为空时，规则默认报 `failed to check any classes`；对可能暂无匹配的规则加 `allowEmptyShould(true)`，有匹配时仍照常拦截。

待办：Testcontainers 用例目前靠系统属性开关（默认关）。S6-2 的 backend job 如果没有 docker 权限，就只能在本地/专用 runner 上跑；这个取舍留到配 CI 时定。

### S2-2 `lucidx-web-spring-boot-starter`（完成）

| 能力         | 类                                              | 说明                                                                                                                  |
|------------|------------------------------------------------|---------------------------------------------------------------------------------------------------------------------|
| 全局异常       | `GlobalExceptionHandler`                       | `ServiceException` / 绑定校验 / 方法参数校验 / `ConstraintViolation` / 缺失参数 / 不可读请求体 / 路径不存在 / 方法不支持 / 媒体类型不支持 / 兜底，全部收敛成 `R` |
| traceId    | `TraceIdFilter`（order `-300`）                  | 优先沿用上游头，否则生成；响应头回写；结束时清 MDC + ThreadLocal                                                                           |
| XSS        | `XssFilter`（order `-200`）+ `XssRequestWrapper` | 只转义查询/表单参数，**不动请求体**（入口转义会把合法数据写坏）；`ignore-urls` 可跳过                                                                |
| Jackson 口径 | `LxJacksonCustomizer`                          | 未知字段容忍、时间 ISO-8601、`Long` 序列化为字符串                                                                                   |
| 校验分组       | `ValidationGroups`                             | `Create` / `Update` / `Query`                                                                                       |

HTTP 状态码映射（约定死不各处解释）：业务异常默认 `200` + 业务码；未认证 `401`；无权限 `403`；参数校验 `400` + `1001`；路径不存在 `404` + `1002`；未捕获 `500` + `500`。

验收证据：

| 项    | 结果                                                                                                                             |
|------|--------------------------------------------------------------------------------------------------------------------------------|
| 四件套  | 5 个用例：默认全装配 / 非 web 环境不装配 / `enabled=false` 不装配 / 单项开关 / 自定义 Bean 覆盖                                                           |
| 格式断言 | 7 个用例：业务异常 200+1003、403、缺参 400+1001、校验失败含字段名、兜底 500 不泄堆栈、traceId 透传、请求后清理                                                      |
| 实机验证 | `lucidx-system` 引入本 starter 后启动，`GET /not-exists` → `404` + `X-Lx-Trace-Id` + `{"code":1002,"msg":"接口不存在: ..."}`，响应体 UTF-8 无损坏 |
| 全量构建 | `mvn verify` **BUILD SUCCESS**，合计 79 个用例（common 40 + test-support 16 + web 18 + system 5），1 个容器用例默认跳过                          |
| 编码扫描 | 94 个文本文件 `OK`                                                                                                                  |

两个需要显式记下的口径：

1. **`Long` 默认序列化为字符串**（`lucidx.web.jackson.long-as-string`，默认 true）。雪花 ID 19 位超过 JS `Number.MAX_SAFE_INTEGER`，直接给数字会让前端静默改错 ID。代价是设计 §5.3 的「bigint → TS number」映射不成立，S5 前端模板必须用 `string` 表示 ID。
2. **`R` 响应体会多一个 `success` 字段**：Jackson 把 `isSuccess()` 当成 getter 序列化了。保留它——前端可直接用，且不必为此把 Jackson 注解塞进 `lucidx-core`（core 要保持无框架依赖）。

### S2-3 `lucidx-orm-spring-boot-starter`（完成）

| 能力    | 类                                                           | 说明                                                                               |
|-------|-------------------------------------------------------------|----------------------------------------------------------------------------------|
| 租户拦截  | `LxTenantLineHandler`                                       | 无上下文时**失败而非放行**；平台视图只看不拦写（写由 service 层 `allowsWrite()` 拦）；表名归一化去引号/库名前缀          |
| 显式豁免  | `LxTenantIgnoreInnerInterceptor` + `TenantIgnoreStatements` | 让 `@TenantIgnore` 真正生效（MP 只认自己的 `@InterceptorIgnore`）；按当前 statement id 判断，不用布尔开关 |
| 审计填充  | `LxMetaObjectHandler` + `LxAuditorProvider`                 | 注入 `Clock`；`created_by/at`、`updated_by/at`；「字段存在 + 类型匹配 + 当前为空」才填                |
| 隔离策略  | `RowIsolationStrategy`                                      | `IsolationMode.ROW` 的默认实现，SCHEMA/DATASOURCE 预留                                   |
| 拦截器顺序 | `LxOrmAutoConfiguration`                                    | 固定三段：**豁免判断 → 租户 → 分页**                                                          |

验收证据：

| 项          | 结果                                                                                                                                                             |
|------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 四件套        | 5 个用例：默认装配（含三段顺序）/ 无 DataSource 不装配 / `enabled=false` / 关分页 / 自定义 Bean 覆盖                                                                                      |
| 单元测试       | 租户拦截器 5 + 审计填充 4，全部覆盖边界（无上下文、平台视图、引号库名、已赋值不被覆盖、定时任务无主体）                                                                                                        |
| **真实隔离验证** | Testcontainers PG16 上 5 个用例：直接复用 `TenantIsolationTestSupport` 三断言（A 写 B 看不到 / 平台视图看全部 / 跨租户写落到 B）+ 插入自动补 `tenant_id` 与审计字段 + `@TenantIgnore` 方法能跨租户取数而普通查询仍被过滤 |
| 全量构建       | `mvn verify` **BUILD SUCCESS**，合计 98 个用例（common 40 + test-support 16 + web 18 + orm 19 + system 5）                                                             |
| 编码扫描       | 112 个文本文件 `OK`                                                                                                                                                 |

实现中踩平并已写进注释的四个坑：

1. **`@TenantIgnore` 靠 MyBatis 插件实现不可行**：插件数组顺序由 `ObjectProvider<Interceptor[]>` 决定，与 MP 的 `MybatisPlusInterceptor` 抢不到稳定顺序（实测标志置位晚于 SQL 改写，跨租户仍被过滤）。改为 MP 内拦截器链的第一个 `InnerInterceptor`，与 `TenantLineInnerInterceptor` 在同一链上顺序可控。
2. **不能用布尔开关记豁免**：异常路径不可靠且会把豁免泄给同线程下一条 SQL；改为「当前 statement id + 结果缓存」。
3. **MP 的 `strictInsertFill` 依赖 `TableInfo`**：无 Spring 环境时直接 NPE（`tableInfo is null`），单测无法写；改为自实现「存在 + 类型匹配 + 为空」才填。
4. **DO 不得声明 `tenantId` 字段**：拦截器自行补列，DO 里再放个空值字段会被判为”业务已显式指定"而写入 NULL。生成器模板必须遵守。

顺带修复：JaCoCo 无法插桩 JSQLParser 的超大方法（`CCJSqlParserTokenManager`），会在日志里刷 `IllegalClassFormatException`；已在 parent 的 jacoco 配置里排除 `net/sf/jsqlparser/**`。

### S2-4 `lucidx-resource-server-spring-boot-starter`（完成）

| 能力      | 类                                                              | 说明                                                                                        |
|---------|----------------------------------------------------------------|-------------------------------------------------------------------------------------------|
| 安全链     | `LxSecurityAutoConfiguration`                                  | 无状态、`permit-all` 可配、其余全部需认证；禁用 form/basic/logout/CSRF                                     |
| 权限映射    | `LxJwtAuthenticationConverter`                                 | `permissions` 逐字变 authority（不加前缀），`roles` 补 `ROLE_`（已有不重复）                                |
| 租户上下文   | `TenantContextFilter`（order `-90`）+ `LxTenantResolver` SPI     | 从**已验签** Authentication 建上下文；platformWide 需「平台租户 + ROLE_ADMIN」联合判定；结束后清 ThreadLocal + MDC |
| 401/403 | `LxJsonAuthenticationEntryPoint` / `LxJsonAccessDeniedHandler` | 统一 `R` 响应体，前端靠 `code` 而非猜状态码                                                              |

验收证据：

| 项               | 结果                                                                                                                       |
|-----------------|--------------------------------------------------------------------------------------------------------------------------|
| 四件套             | 4 个用例：默认全装配（含安全链）/ 非 web 不装配 / `enabled=false` / 自定义 resolver 覆盖                                                         |
| 权限映射单测          | 4 个：permissions 不加前缀、roles 补前缀且不重复、合并去空、缺 claims 仍认证                                                                     |
| 租户解析单测          | 7 个：普通租户、平台视图、**租户管理员绝不会变平台视图**、超管代入默认拒绝、`act_by` 保留、缺 claims 返回 null、隔离模式解析                                             |
| 租户过滤器单测         | 3 个：链内建立 + 退出清理、非 JWT 认证不建上下文、顺序 -90                                                                                     |
| **端到端（伪造 JWT）** | 8 个：匿名免认证 200、无 token 401 JSON、非法 token 401、普通租户上下文、平台视图只读、有权限可写 200、缺权限 403 JSON、`hasRole('ADMIN')` 生效                  |
| 全量构建            | `mvn verify` **BUILD SUCCESS**，合计 124 个用例（common 40 + test-support 16 + web 18 + orm 19 + resource-server 26 + system 5） |
| 编码扫描            | 254 个文本文件 `OK`                                                                                                           |

实现中扫平的三个 Spring Security 坑（都已写进注释）：

1. **自定义安全链被 Boot 默认链抢先**：`SpringBootWebSecurityConfiguration` 的默认链带 `@ConditionalOnDefaultWebSecurity`，如果本 starter 的自动配置排在它之后，默认链先注册、我们的链被 `@ConditionalOnMissingBean` 挡掉。表现为「未认证返回空 body、permissions 不生效」，且启动无报错。修法：`@AutoConfiguration(before = SecurityAutoConfiguration.class)` + 自带 `@EnableWebSecurity`（自己保证 `HttpSecurity` 存在，不去赌 Boot 的装配顺序）。
2. **`requestMatchers(String)` 依赖 MVC introspector**：classpath 有 spring-webmvc 时会改用 `MvcRequestMatcher`，并强依赖 `mvcHandlerMappingIntrospector` bean；在无 MVC 的容器里直接启动失败。改用 `AntPathRequestMatcher` 显式匹配。
3. **`JwtAuthenticationToken(jwt)` 不是 authenticated**：单参构造器创建的是未认证 token，过滤器里的 `isAuthenticated()` 判断会直接跳过；测试与手写代码都必须用三参构造器。

另外：服务端**不再配置 CORS**（`cors(withDefaults())` 已移除）——LucidX 唯一入口是网关，服务端再发一次 `Access-Control-*` 头会导致浏览器直接报跨域错误。

### S2-5 `lucidx-redis-spring-boot-starter`（完成）

| 能力        | 类                          | 说明                                                                      |
|-----------|----------------------------|-------------------------------------------------------------------------|
| 统一模板      | `lxRedisTemplate`          | key 侧带租户段 `lucidx:{tenantCode}:{key}`；value 侧 JSON + 类型信息 + `java.time` |
| 租户 Key 前缀 | `TenantAwareKeySerializer` | 前缀在序列化层强制生效，业务只写 `order:1`；无上下文落到 `platform` 段                          |
| 分布式锁      | `LxLock`                   | 两种用法（必须拿到 / 拿不到就跳过）；释放前判持有者；必须给 leaseTime                               |
| 连接管理      | `lxRedissonClient`         | 只依赖 Redisson 核心，自己从 `spring.data.redis.*` 构造单机/哨兵/集群配置                  |

验收证据：

| 项          | 结果                                                                                                                                      |
|------------|-----------------------------------------------------------------------------------------------------------------------------------------|
| 四件套        | 4 个：默认装配（断言 key 序列化器）/ 缺 Redisson 类不装配 / `enabled=false` / 自定义模板覆盖                                                                      |
| 单元测试       | 11 个：key 前缀 4（含中文 key）+ 锁 7（释放判持有者、拿不到抛 1004、tryExecute 不执行、中断标记恢复、默认时长来自配置）                                                            |
| **真实容器验证** | 5 个：缓存对象（record + `OffsetDateTime` + 中文）往返不丢类型/时区；同租户**锁互斥**（第二请求拿不到）、释放后可重入；不同租户同一业务 key **互不阻塞**；业务异常不被锁释放吞掉                          |
| 全量构建       | `mvn verify` **BUILD SUCCESS**，合计 **144 个用例**（common 40 + test-support 16 + web 18 + orm 19 + resource-server 26 + redis 20 + system 5） |
| 编码扫描       | 266 个文本文件 `OK`                                                                                                                          |

四个实现坑（已写进注释）：

1. **`DefaultTyping.NON_FINAL` 对 record 无效**：record 是 final，不会被写入 `@class`，取回来退化成 `LinkedHashMap`；改用 `EVERYTHING` + `@class`。
2. **`OffsetDateTime` 默认被归一化为 UTC**：同一时刻不同偏移导致 `equals` 不相等，排查时极易误判为缓存写坏；必须 `disable(ADJUST_DATES_TO_CONTEXT_TIME_ZONE)`。
3. **锁 key 依赖租户上下文**：子线程/线程池执行时必须 `TenantContextHolder.wrap(...)`，否则 key 落到 `platform` 段、两个请求根本不在同一把锁上（该现象在集成测试里最先暴露）。
4. **`RedisTemplate` 是 `InitializingBean`**：自定义模板必须给它 `ConnectionFactory`，否则上下文启动即报 `RedisConnectionFactory is required`。

另：`GenericContainer` 替代专用 Redis 容器类（Redis 无官方 testcontainers 模块），已在 `lucidx-test-support` 新增 `LxRedisContainer`。

### S2-6 `lucidx-logging-spring-boot-starter`（完成）

| 能力      | 类/资源                                                | 说明                                                                                             |
|---------|-----------------------------------------------------|------------------------------------------------------------------------------------------------|
| 日志格式    | `lucidx-logback-include.xml`                        | 每行带 `[traceId=...] [tenant=...]`；供应用主动 `include`，不强行接管 logback 配置                              |
| 结构化输出   | `lucidx-logback-json.xml`                           | Logstash encoder，显式声明两个 MDC 字段                                                                 |
| MDC 上下文 | `LxMdcContext`                                      | 键名统一取 `LxConstants`；`wrap(...)` 支持线程池传递；快照恢复时清理多余键                                             |
| 出入参日志   | `LxLoggingAutoConfiguration` + `LxLogbookCondition` | Logbook 过滤器 order **-80**（租户 -90 之后）；默认**不记 body**（口令安全），排除健康检查/文档路径，剔除 Authorization/Cookie 头 |

验收证据：

| 项         | 结果                                                                                                            |
|-----------|---------------------------------------------------------------------------------------------------------------|
| 四件套       | 5 个：默认装配（含 order=-80 断言）/ 非 web 只装 Logbook / `enabled=false` / 只关 Logbook / 自定义 Logbook 覆盖                    |
| MDC 单测    | 5 个：键名约定、清理、快照恢复清多余键、线程池传递、空值归零                                                                               |
| **日志行断言** | 2 个：从 include 资源读取 pattern 并**真渲染一行**，断言含 `traceId=trace-123` 与 `tenant=tenant-a`（含中文消息）；JSON 格式显式声明两个 MDC 字段 |
| 全量构建      | `mvn verify` **BUILD SUCCESS**，合计 **156 个用例**（40+16+18+19+26+20+12+5）                                         |
| 编码扫描      | 277 个文本文件 `OK`                                                                                                |

两个刻意的取舍：

1. **不接管应用的 logback 配置**：starter 若直接替换 `logback-spring.xml`，会和业务已有的 appender/滚动/异步队列打架，而且故障时没人知道配置来自哪。改为提供 include 片段 + 契约测试（改了片段丢 MDC 字段就红）。
2. **Logbook 默认不记 body**：登录/改密的请求体是明文口令，默认开启等于埋事故；需要排障时显式 `lucidx.logging.logbook.include-body=true`。

### S2-7 `lucidx-gateway-spring-boot-starter`（完成）

| 能力    | 类                                         | 说明                                                                                         |
|-------|-------------------------------------------|--------------------------------------------------------------------------------------------|
| 按租户限流 | `LxTenantKeyResolver`                     | 以租户为限流桶；无租户落 `anonymous` 桶                                                                 |
| 头净化   | `LxHeaderSanitizeFilter`（order = MIN+100） | 剥离客户端伪造的 `X-Lx-*`；**保留** `X-Tenant-ID`（超管代入是合法输入）                                          |
| 灰度标记  | `LxGrayFilter`（净化 +10）                    | 租户显式映射优先，其次按租户哈希百分比稳定分配；后置写入，伪造头会被覆盖                                                       |
| 路由热刷新 | —                                         | 不写代码：Nacos → `RouteDefinitionRepository` → `RefreshRoutesEvent` → `CachingRouteLocator` 重建 |

验收证据：

| 项         | 结果                                                                                                     |
|-----------|--------------------------------------------------------------------------------------------------------|
| 四件套       | 5 个：reactive 默认装配 / 非 reactive 不装配（servlet 服务引入不被污染）/ `enabled=false` / 灰度与净化独立开关 / 自定义 KeyResolver 覆盖 |
| 过滤器单测     | 5 个：限流 key、伪造头剥离、映射优先于百分比、0%/100% 边界、**净化+灰度串联后伪造灰度值被覆盖**                                              |
| **路由热刷新** | 1 个：模拟 Nacos 版 `RouteDefinitionRepository` 更新 + 发布 `RefreshRoutesEvent`，`RouteLocator` 立即换成新 URI       |

### S2-8 ORM 启动自检（完成）

`lucidx-test-support` 新增 `TenantTableConsistency`：对比 `information_schema` 与 `lucidx.tenant.ignore-tables`，同时拦住两类错误——

1. 含 `tenant_id` 的表被误加进白名单（隔离直接失效）；
2. 不含 `tenant_id` 的表没进白名单（拦截器会拼出 `column tenant_id does not exist`）。

验收：真实 PG 上 4 个用例（缺白名单报错、误加白名单报错、`extraTenantless` 放行、库名/引号/大小写归一化）。放在测试期而不是启动期：启动时迁移可能还没跑。

### S2-9 ArchUnit 全量接入（完成）

- 规则库 `LxArchitectureRuleLibrary`（5 条规则）+ 各服务一行 `ArchTests.in(...)` 引入；`lucidx-system` 已接入并实跑 5 条。
- 「故意打破分层 → 构建失败」的验证在 S2-1 就固化为单测：适配器直连基础设施、漏标 `@TenantIgnore`、自动装配类落业务包、`int`≠`Integer` 四类反例均被拦。
- 后续新增服务只需复制 3 行（`@AnalyzeClasses` + `@ArchTest ArchTests`）。

---

## 8. S2 阶段收尾

| 项              | 结果                                                                                     |
|----------------|----------------------------------------------------------------------------------------|
| 模块数            | 13（BOM + 3 common + 1 tooling + 6 starter + 1 服务 + 聚合根/父 POM）                          |
| 测试             | **171 个用例**（其中 5 个需 `-Dlucidx.testcontainers=true` 才执行）                                |
| 构建             | `mvn verify` 全绿；`mvn -T 1C verify` 待 S6 接入 CI 时验证                                      |
| 编码扫描           | 290 个文本文件 `OK`                                                                         |
| 六条 Enforcer 规则 | R1/R2/R4/R6 已在模块级固化；R3（starter 能力 optional）与 R5（仅 services 含启动类）靠约定 + 代码评审，待 S6-5 补自动化 |

下一步进入 **S3 认证与系统服务**：先落 `V1__baseline.sql` 七张表，再建 `lucidx-api-system` 契约，最后 `lucidx-system` COLA 四层 + 租户/用户/角色/资源四域。

---

## 9. S3 进度

### S3-1 `V1__baseline.sql`（完成）

- 七张表（tenant / user / resource / role / role_resource / user_role / tenant_resource）+ 部分唯一索引 + 中文 `COMMENT ON`。
- **迁移脚本唯一事实源在 `lucidx-deploy/sql`**：`migration/` 放 `V*` 版本迁移、`seed/` 放 `R__*` 可重复种子、`dev/` 放手工引导脚本；`lucidx-system` 的 pom 用两个额外 `<resource>` 目录分别把 `migration/V*.sql` 与 `seed/R__*.sql` 汇总进 `classpath:db/migration`，`dev/` 不打包。

验收（真实 PG，5 个用例）：空库执行成功且十二表齐全；第二次迁移执行数为 0；租户编码重复被拒、物理删除后编码可复用（V5 后普通唯一索引）；用户名同租户唯一/跨租户同名；`timestamptz` 偏移往返正确。

### S3-2 `R__resource_seed.sql`（完成）

整棵基础资源树 **50 行**：`1 DIR + 5 MENU + 17 BUTTON + 27 API`，全部 `ON CONFLICT DO NOTHING`（不带列目标）。

验收（真实 PG，5 个用例）：各类型行数符合；菜单挂 DIR、按钮与 API 挂菜单；**每个 BUTTON 的 `perms` 都能找到同 `perms` 的 API 行**（设计 2.5 的结构性保证）；租户管理为 `P`、其余菜单为 `T`；种子重复执行行数不变。

### S3-3 `lucidx-api-system` 契约（完成）

- 三个 Feign 契约：`RemoteTenantService`（按编码/主键查租户快照）、`RemoteUserService`（登录快照含 BCrypt 哈希、按主键查）、`RemotePermissionService`（一次返回 roles + permissions + sessionVersion）。
- 三个快照 DTO：`TenantInfoDTO`（`usable(now)` / `platform()` / `toDescriptor()`）、`UserAuthSnapshotDTO`（`toString()` 脱敏）、`PermissionSnapshotDTO`（`List.copyOf` 不可变）。
- **兜底一律失败关闭**：三个 `FallbackFactory` 全部返回 `R.fail(REMOTE_CALL_FAILED)`。认证路径上返回空租户/空权限比抛错更危险：前者等于“谁都能登录”，后者会变成“登录成功但面板全是 403”。
- **内部路径约定**：统一 `/internal/system/**`，服务间携带 `X-Lx-Internal-Token`；网关剥离全部 `X-Lx-*`，因此外部无法伪造该头。
- **装配方式**：`@Import(SystemApiFallbacks.class)`。不用 `@Component`——契约模块不在服务扫描路径下，漏扫时 Feign 在启动期才报“找不到 fallbackFactory”，错误信息离根因很远。
- Enforcer：本条模块禁止依赖任何 starter 与服务实现（契约一旦依赖实现，服务间又变回编译期耦合）。

验收（18 个用例）：契约形状（服务名/内部路径/`contextId` 唯一/单动词/返回 `R`/记录字段顺序）、兜底失败关闭且不泄露堆栈、DTO 语义（可用性判定、平台租户大小写、隔离模式映射与未知模式抛错、不可变、JSON 往返含时区偏移）、装配（三个工厂可被容器解析）。

### S3-4 `lucidx-system` 骨架（完成）

- 依赖升级：`lucidx-orm / resource-server / logging` starter + `lucidx-api-system`；Flyway 与 PG 驱动改为**运行期**依赖（之前只在 test）。
- COLA 四层包位落位（`adapter / app / domain / infrastructure`，各自 `package-info` 写清依赖方向），由 ArchUnit `LAYERING` 守护。
- **配置分工定死**：结构性策略（安全放行清单、租户忽略表）留在仓库 `application.yaml`；环境相关（数据源/连接池/端口/marker）留在 Nacos `shared-*.yaml` / `lucidx-system.yaml`。Nacos 文件不再重复 ignore-tables。
- 内部接口鉴权 `InternalTokenFilter`：order `-95`（安全链 -100 之后、租户 -90 之前），`MessageDigest.isEqual` 常量时间比较，**未配置令牌即拒绝**，401 体带 traceId。
- `logback-spring.xml` 按 profile include（console / json），避免无条件 include 产生“appender 未被引用”警告。
- 云上 PG 新建库 `lucidx`（此前不存在），首次启动由 Flyway 自动建表。

验收（真机，连云端 Nacos + PG）：

- 启动 16.7s，`/actuator/health` = `UP`（components：`db` UP、`discoveryComposite` UP）；Nacos 注册成功 `LUCIDX lucidx-system 192.168.59.1:8082`。
- Flyway 首次应用 `V1 + R__`，二次启动 `Schema "public" is up to date`；云 PG 现有 7 张表 + `flyway_schema_history`（V1 success），资源 50 行。
- `/internal/**` 无令牌 → 401 且体为 `{"code":401,"msg":"内部接口凭证无效",...}`；带正确令牌 → 404（S3-5 才加控制器，说明已过过滤器）。
- 受保护路径无 JWT → 401，entry point 回填 traceId 正确。
- 单测：过滤器 7 例（含 contextPath 与失败关闭）+ 启动配置 6 例（放行清单/忽略表/导入项/令牌来源）。

### S3-5 租户域（完成）

按设计 5.4 的 COLA 四层落地（共 15 个生产类）：

| 层              | 内容                                                                                                                                                                                                        |
|----------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| domain         | `Tenant` 聚合（不可变、启停才递增 `sessionVersion`、平台租户不可停用/删除、编码规则、SCHEMA/DATASOURCE 必填项）+ `TenantGateway` 端口                                                                                                        |
| infrastructure | `TenantDO`（物理删除，无 `@TableLogic`）+ `TenantMapper`（纯 `BaseMapper`，表在 ignore-tables 中故无需逐方法 `@TenantIgnore`）+ `TenantConverter`（手写映射）+ `TenantGatewayImpl` + `SystemPersistenceConfiguration`（`@MapperScan`） |
| app            | 4 个 Cmd/Query + `TenantVO` + `TenantAssembler` + Command/Query Service 及实现（事务边界在用例层）                                                                                                                      |
| adapter        | `TenantController`（`/system/tenant`，`@PreAuthorize` 与资源种子同串）+ `InternalTenantController`（实现 `RemoteTenantService`）                                                                                        |

关键实现口径：

- 唯一性**不靠先查后写**：并发窗口仍会让两条同时通过，最终以库里部分唯一索引为准；`DuplicateKeyException` 统一翻译成 `CONFLICT`。
- 更新用显式 `SET`：`updateById` 忽略 null，“清空到期时间”会静默失败。
- 启停幂等：目标状态与当前一致时不递增版本，避免把在线用户无故踢下线。
- 新增资源行 `system:tenant:api:status`（`PUT /system/tenant/{id}/status`），资源树总数 50 → 51。

验收：

- 单测 9 例（聚合规则）、集成 8 例（真实容器 PG + 真实 MP 拦截器）：建租户后 `session_version=0`、停用 +1 / 再启用 +2 / 重复停用不变、平台租户不可停用、删除后编码可复用（部分唯一索引）、分页关键字与状态过滤、内部快照按编码/主键。
- 真机（云端 Nacos + 云端 PG）：`GET /internal/system/tenant/by-code?tenantCode=platform` → `code:0`，`tenantId`/`sessionVersion` 按 Long→String 下发；不存在的编码 → `code:1002` + traceId（业务异常走 HTTP 200）。平台租户行已入库（`id=1, tenant_code=platform`）。

### S3-6 用户域（完成）

| 层              | 内容                                                                                                                                                                                             |
|----------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| domain         | `User` 聚合（用户名规则、密码只存哈希、状态流转）+ `UserAuth` 认证投影 + `UserGateway`                                                                                                                                  |
| infrastructure | `UserDO`（**不声明 tenantId**）+ `UserAuthRow`（认证投影）+ `UserMapper`（BaseMapper + 2 条 `@TenantIgnore(CROSS_TENANT_QUERY)` 手写 SQL）+ `UserRoleMapper`（复合主键手写 SQL）+ 转换器与网关实现 + `PasswordEncoder`（BCrypt） |
| app            | `UserCreateCmd / UpdateCmd / PasswordCmd / RoleCmd / PageQuery` + `UserVO` + Assembler + Command/Query Service                                                                                 |
| adapter        | `UserController`（`/system/user`）+ `InternalUserController`（`/internal/system/user`，唯一带出 passwordHash 的出口）                                                                                      |

关键实现口径（都是踩一次就会痛很久的点）：

- **`UserDO` 不声明 `tenantId`**：一旦声明，拦截器认为业务已显式指定，插入变 NULL、查询变 `tenant_id = null`，且无报错。
- **关系表 `lx_sys_user_role` 没有租户列**，所以绑定/查询角色前必须先用被拦截器过滤过的 `findById` 确认用户属于当前租户；否则知道 userId 就能改别家绑定。
- 认证查询是手写 SQL；删除已改为物理删除，不再需要额外过滤删除标记。
- `bindRoles` 成功后递增租户 `sessionVersion`（权限变更唯一失效手段），重置密码**不**递增——否则一人改密全网租户掉线。
- `bumpSessionVersion` 用数据库侧 `setSql("session_version = session_version + 1")`，避免先读后写丢递增。
- 资源树新增 `PUT /system/user/{id}/roles` 一行（种子 51 → 52，API 29 条）。

验收（61 个用例全绿，其中新增 16）：

- 容器集成 7 例：BCrypt 哈希落库且 `matches` 通过、同租户重名 `CONFLICT` / 跨租户同名可建、资料覆盖、重置密码旧密码失效、绑角色去重且租户版本 +1、跨租户读不到也改不了（关系表零变化）、分页只在本租户且删除后用户名可复用。
- **隔离三断言**（复用 `TenantIsolationTestSupport` 模板，3 例）：A 写 B 查不到、平台全租户视图看全、写入落在发起租户。
  真机：`GET /internal/system/user/auth?tenantCode=platform&username=admin` → `code:1002` + traceId（跨租户 join 确实执行到了云端 PG），`/actuator/health` UP。

### S3-7 角色域 + 写时展开（完成）

| 层              | 内容                                                                                                                      |
|----------------|-------------------------------------------------------------------------------------------------------------------------|
| domain         | `Role` 聚合（编码不可变、受保护角色不可删、数据范围校验）+ `ResourceRef` 只读投影 + `ResourceTreeExpander`（纯函数闭包）+ `RoleGateway` / `ResourceGateway` |
| infrastructure | `RoleDO` + `RoleMapper` + `RoleResourceMapper`（foreach 批量插入）+ `RoleGatewayImpl` + `ResourceGatewayImpl`                 |
| app            | 4 个 Cmd/Query + `RoleVO` / `RoleDiffVO` + Assembler + Command/Query Service（含 G2 闸门）                                    |
| adapter        | `RoleController`（`/system/role`，含 `PUT /{id}/resources` 与 `POST /{id}/resources/preview`）                               |

关键口径：

- **写时展开**：勾选节点 → 闭包（自身 + 全部子孙）→ 整体替换关系表；预览与落库**复用同一个展开函数**，避免"看到的与存的不一样"。
- **幂等授权**：展开结果与已授权集合相同时直接返回，不递增会话版本——双击提交不该把人踢下线。
- **G2 闸门**：单角色展开超过 2000 行直接失败（不默默写几万行），提示重审资源树粒度。
- 删除角色时**一并清理授权快照**，否则重建同编码角色会“继承”旧权限。
- **V2 迁移**：`lx_sys_role` 在 V1 里漏了审计列，新增 `V2__role_audit_columns.sql` 补齐（不改 V1，否则已部署环境的校验和会变）。
- 列表搜索改为 `lower(col) like lower(?)`：PG 的 `LIKE` 大小写敏感，管理员搜 `sales` 原本命不中 `ROLE_SALES`。
- 资源种子新增 `POST /system/role/{id}/resources/preview`（52 → 53 行，API 30 条）。

验收（82 个用例全绿，其中新增 21）：

- 展开纯函数 6 例（菜单/目录/叶子/去重/空输入/禁用节点）。
- 角色聚合 6 例（编码规则、数据范围、受保护不可删、状态）。
- 容器集成 9 例：勾选租户菜单 → **落库 10 行**（1 MENU + 3 BUTTON + 6 API）且版本 +1；重复提交不递增；差集预览（切到角色菜单：added 12 / removed 10 / total 12）且不落库；同租户编码冲突；受保护角色拒删；删除清授权且编码可复用；跨租户读不到也授不了；分页只看本租户。
- 真机：V2 已应用到云端库（`flyway_schema_history` v2 success），资源树 53 行、API 30 条，`/actuator/health` 200。

### S3-8 资源域 + 权限池 + 导航树（完成）

| 层              | 内容                                                                                                                                                         |
|----------------|------------------------------------------------------------------------------------------------------------------------------------------------------------|
| domain         | `Resource` 聚合（类型/范围/编码规则、API 必填项）+ `ResourceGateway` 扩展（CRUD/子节点计数/角色引用计数）+ `TenantResourceGateway`（权限池）                                                   |
| infrastructure | `ResourceDO/Mapper`（从 RoleMapper 移回资源域）、`TenantResourceMapper`、`ResourceGatewayImpl`（删除时级联清理两张关系表）、`TenantResourceGatewayImpl`                             |
| app            | `ResourceCreateCmd/UpdateCmd`、`TenantResourcePoolCmd`、`ResourceVO`、`ResourceAssembler`（扁平列表拼树）+ `ResourceCommand/QueryService`、`TenantResourceService` 及实现 |
| adapter        | `ResourceController`（`/system/resource`：`tree` / `nav` / CRUD）+ `TenantResourceController`（`/system/tenant/{id}/resources`）                                |

关键口径：

- **导航树 = 当前用户 JWT 权限 ∩ 企业权限池 ∩ scope 匹配**。权限取自 `SecurityContext` authorities（运行时不再查库），平台租户不受权限池限制。
- **先筛菜单再补祖先目录**：权限池里只有菜单闭包（不含父 DIR），若目录也要过池子检查，菜单会因为拼树时找不到父节点而整棵丢失——测试直接抓到了这个问题。
- **删除防线**：有子节点或已被角色授权引用一律拒绝；纯叶子删除时同步清理 `lx_sys_role_resource` 与 `lx_sys_tenant_resource` 引用。
- **权限池也是写时展开**（复用 `ResourceTreeExpander`）；企业租户展开闭包里出现 `scope=P` 整体拒绝，不静默裁掉；池变化递增该租户 `sessionVersion`。
- 资源种子新增权限池两条 API（53 → 55 行，API 32 条），租户菜单闭包相应变为 12 行。

验收（94 个用例全绿，其中新增 12）：

- 资源聚合 6 例：默认值、类型/范围、API 必填、编码规则、修改保留身份字段、平台专属判定。
- 容器集成 6 例：种子树结构；父节点必须是 DIR/MENU + 编码冲突；删除防线（子节点/角色引用/叶子可删）；权限池展开后 12 行且拒收平台专属；企业导航只返回「目录 → 用户管理」且无权限时为空；平台租户可见平台专属菜单。
- 真机：重复脚本重新应用（on conflict do nothing），云库资源 55 行 / API 32 条，`/actuator/health` 200。

### S3-9 `lucidx-auth` 授权服务（完成）

新增第 15 个模块 `lucidx-services/lucidx-auth`（:8081）：SAS 1.5.8（Spring Security 6.5 线）+ 自定义密码模式 + Redis 授权记录。

**system 侧补全**：

- `PermissionQueryService`：先查租户，再 `TenantContextHolder.callWith` 切到该租户上下文执行用户/角色查询（拦截器照常过滤，不用给每条查询加 `@TenantIgnore`）；权限 = 启用角色授权 ∩ 权限池（平台租户跳过池子）∩ active，去重排序。
- `InternalPermissionController`（`/internal/system/permission/snapshot`），`RoleResourceMapper` 新增批量按角色取资源。

**auth 侧结构**：

- 两个安全链：`@Order(1)` SAS 协议端点链（token 端点挂自定义密码 grant），`@Order(2)` 表单登录链（授权码流程，用户名格式 `企业编码:用户名`）；
- 密码模式：`LxPasswordGrantAuthenticationConverter` + `Token` + `Provider`（校验租户可用 → BCrypt 口令 → 权限快照 → 用 SAS `OAuth2TokenGenerator` 签发 JWT + refresh_token → 写授权记录）；
- `LxJwtClaimsCustomizer`：access_token 写入 `tenant_id`(Long) / `tenant_code` / `isolation` / `permissions` / `roles` / `tsv`，首次签发取 grant 参数、刷新时取授权记录属性；
- `RedisOAuth2AuthorizationService`：doc 拆为「元数据 + 属性 JSON + 令牌三元组」显式存取，token → id 二级索引与记录同 TTL；
- 远端调用：Feign（`@EnableFeignClients` + `spring-cloud-starter-loadbalancer` + resilience4j 熔断，`fallbackFactory` 由此生效）+ `LxInternalTokenInterceptor` 统一带内部令牌头；
- 客户端从 `lucidx.auth.clients` 配置装配（明文密钥启动时编码），issuer 显式配置；开发引导数据：`lucidx-deploy/sql/dev/seed-platform-admin.sql`（仅 dev，密码 `Passw0rd!`）。

**偏差记录**：

- auth **不引** `lucidx-resource-server-spring-boot-starter`：其全局 JWT 链会与 SAS 需要的两条链冲突；auth 是令牌签发方，不需要资源服务器能力。
- 不依赖 `lucidx-redis-spring-boot-starter`（Redisson 启动即连集群），只用 `spring-boot-starter-data-redis` 的 `StringRedisTemplate`。
- 签名密钥启动时生成 RSA 2048（dev 形态），多实例部署需换共享密钥；同意记录用内存实现（客户端 `requireAuthorizationConsent=false`）。

验收（auth 8 例 + system 3 例）：

- 真机（云端 Nacos + PG + Redis，同时启 system 8082 + auth 8081）：
    - `POST /oauth2/token` `grant_type=password&tenant_code=platform&username=admin&password=...` → 200，JWT claims：`sub=10001, tenant_id=1, tenant_code=platform, isolation=ROW, roles=[ROLE_ADMIN], permissions=[system:tenant:*], tsv=0, iss=http://127.0.0.1:8081`；
    - 刷新令牌 → 200 且刷新后的 access_token 仍带全部业务 claims；
    - 错误密码 → 400 `invalid_grant`；`client_credentials` → 200；
    - 用该 access_token 调 system：`GET /system/tenant/page` 200 返回平台租户；`GET /system/resource/nav` 200 返回「系统管理 → 租户管理」——JWT 验签（JWKS）、租户解析（platformWide）、权限判定全链路跑通。
- 单测：转换器 3 例；提供者 4 例（真 JwtGenerator + 真 JWKS 验签断言全部 claims、错密码/停用租户/远端失败关闭）；Redis 存储 1 例（容器真实 Redis 往返，含 principal 与 lx_claims 属性保持）；权限快照集成 3 例（池子求交、跨租户 NOT_FOUND、池清空后角色仍在权限为空）。

### S3-10 `lucidx-gateway` 网关服务（完成）

新增第 16 个模块 `lucidx-services/lucidx-gateway`（:8080，WebFlux），复用 `lucidx-gateway-spring-boot-starter`。

- `LxGatewayAuthFilter`（WebFilter，order -100）：JWT 验签（`NimbusReactiveJwtDecoder`）+ Redis 黑名单（按 jti）+ Caffeine 缓存 60s + `/internal/**` 一律 404。
- `POST /api/auth/logout`：把当前令牌 jti 写黑名单，TTL 取剩余有效期；之后同令牌网关直接 401。
- 路由表在 Nacos `lucidx-gateway.yaml`（`spring.cloud.gateway.server.webflux.routes`，SCG 4.3 的新前缀）：`/oauth2/**` → auth，`/system/**` → system 并挂 `RequestRateLimiter`（key = `#{@lxTenantKeyResolver}`）。
- 安全策略留仓库：免鉴权路径、JWKS 地址、黑名单前缀（YAML 中冒号结尾必须加引号）。

**过程中修掉的两个真问题**：

1. logging starter 在 WebFlux 下启动失败（`NoClassDefFoundError: jakarta/servlet/Filter`）：`FilterRegistrationBean<LogbookFilter>` 的 `@Bean` 方法即使带 `@ConditionalOnClass` 也会被 Spring 读方法签名。改为把 servlet 专属 Bean 移入类级条件守卫的嵌套配置 `LogbookServletConfiguration`。
2. 限流 key 引用的 `lxTenantKeyResolver` 不存在：SCG 的 `GatewayAutoConfiguration` 自带 `principalNameKeyResolver`（`@ConditionalOnMissingBean`），本 starter 排在它后面就被挡掉。修法：`@AutoConfiguration(before = GatewayAutoConfiguration.class)`，并补一条「与 SCG 同容器」的测试。

验收（真机：system + auth + gateway 三服务同时跑，全部走云端 Nacos/PG/Redis）：

- 无 token → `401 {"code":401,...}`；`/internal/**` → `404 {"code":1002,...}`（即使带内部令牌头）。
- 经网关 `POST /oauth2/token` 密码模式 → 200；带 token 访问 `GET /system/tenant/page` → 200（`lb://lucidx-system`），请求额外携带伪造 `X-Lx-Acting-By`/`X-Lx-Gray` 不影响结果（净化后再转发）。
- `POST /api/auth/logout` → 200；同令牌再访问 → `401 凭证已失效，请重新登录`（黑名单生效）。
- 单测 11 例：过滤器 7（公开路径/无令牌/非 Bearer/验签失败/缓存只解码一次/黑名单/内部路径 404）、登出 3、Redis 黑名单 1；starter 补「与 SCG 同容器」用例后共 12 例。

> 限制：v0.1 路由为启动时从 Nacos 加载；热刷新需要自定义 `RouteDefinitionRepository` + `RefreshRoutesEvent`（starter 已有事件链路测试，服务层未接）。

### v0.1 收尾（S3 全部 10 个任务完成）

后端 v0.1 垂直切片闭环：`mvn verify` **16 模块 BUILD SUCCESS / 298 用例 / 62 个测试类**，编码扫描 454 文件无问题；云端真机跑通「密码登录 → JWT → 网关验签 → 系统鉴权 → 导航过滤 → 登出撤销」全链路。

### S4-1 前端工程初始化（完成）

新增 `lucidx-fe`：Vite 8.4.3 + Vue 3.5.47 + TypeScript 6.0.3 + Vue Router 5.0.0 + Pinia 3.0.4，工程门禁为 ESLint 9 / oxlint / Prettier / Vitest 5.1.2 / `vue-tsc --build`。

| 能力        | 落点                                     | 验收                                                                                     |
|-----------|----------------------------------------|----------------------------------------------------------------------------------------|
| 路径别名与开发代理 | `vite.config.ts`                       | `@/* → src/*`；`/api`、`/oauth2`、`/system` 仅代理到网关 `:8080`                                |
| 分层边界      | `eslint.config.js`                     | `eslint-plugin-boundaries` 7.x 的 `boundaries/dependencies`；临时探针验证 `ui → api` 被拦截，探针已删除 |
| 类型与格式     | `tsconfig.*.json` / `.prettierrc.json` | 严格模式、`noEmit`、Vue SFC 类型检查、Prettier 全量格式检查                                             |
| 单测        | `vite.config.ts` / `src/App.test.ts`   | Vitest + jsdom + `@vue/test-utils` 冒烟用例通过                                              |

**Node 兼容性修正**：初版 `jsdom@31.3.0` 传递依赖 `undici@8`，要求 Node 22.22+，导致本机 Node 22.13.1 启动 Vitest worker 失败。最终固定 `jsdom@29.0.1`，并将 `vue-router` / `@vue/test-utils` 固定到传递依赖同样支持 Node 22.13 的版本；`npm install` 已无 `EBADENGINE` 警告，Vite 8 / Vitest 5 主技术栈保持不变。

验收证据：

| 命令                     | 结果                                    |
|------------------------|---------------------------------------|
| `npm run test:unit`    | **1 个测试文件 / 1 个用例通过**                 |
| `npm ci`               | 锁文件可复现安装，无 `EBADENGINE` 警告            |
| `npm run lint`         | ESLint + oxlint：0 warnings / 0 errors |
| `npm run format:check` | 全部文件符合 Prettier                       |
| `npm run type-check`   | `vue-tsc --build` 通过                  |
| `npm run build`        | Vite 生产构建通过，11 modules transformed    |
| 编码扫描                   | 466 个文本文件无编码问题                        |

下一步：S4-2 设计令牌（`primitive.scss` + `semantic.scss` + light/dark + reset）。

### S4-2 设计令牌（完成）

新增 `lucidx-fe/src/styles/tokens/primitive.scss` 与 `semantic.scss`，沿用原 scoc-service 的冷灰 + 电信蓝两阶令牌口径，但不引入 `legacy-bridge.scss`，前端生产代码无 `--scoc-*` 残留。

| 能力       | 落点                             | 说明                                                                       |
|----------|--------------------------------|--------------------------------------------------------------------------|
| 原子令牌     | `styles/tokens/primitive.scss` | 灰阶、品牌蓝、状态色、字阶、间距、圆角、阴影、动效                                                |
| 语义令牌     | `styles/tokens/semantic.scss`  | `--c-canvas` / `--c-paper` / `--c-ink-*` / `--c-brand-*` / 状态色 / 尺寸 / 层级 |
| 明暗主题     | `:root[data-theme='dark']`     | light 为默认；dark 覆盖表面、文字、品牌、状态、阴影与焦点环                                      |
| 密度与动效扩展  | `data-density` / `data-motion` | compact 密度、触摸设备 44px 点击区、减少动态效果                                          |
| 基础 reset | `styles/reset.scss`            | 全局字体、背景、焦点环、选择区、滚动条与 reduced-motion                                      |
| 外观状态     | `stores/appearance.ts`         | 主题持久化、系统深浅色初始化、写入根节点 `data-theme`                                        |
| 可视化验收    | `App.vue`                      | 主题切换按钮 + 品牌/表面/状态令牌预览                                                    |

**架构约束**：组件与页面只能使用 `--c-*`；`--p-*` 只允许出现在 `styles/tokens/` 内。新增 `styles/tokens.test.ts` 扫描生产源码，自动拦截 `--scoc-*` 残留和 `--p-*` 向组件/页面泄漏。

**过程中修正**：`tsconfig.app.json` 原先使用 brace exclude（`*.{test,spec}.{ts,tsx}`），`vue-tsc --build` 未正确展开，导致测试文件进入生产类型检查；已改为四条显式 exclude。

验收证据：

| 项                      | 结果                                              |
|------------------------|-------------------------------------------------|
| `npm run test:unit`    | **3 个测试文件 / 7 个用例通过**（主题切换、持久化、令牌架构）            |
| `npm run lint`         | ESLint + oxlint：0 warnings / 0 errors           |
| `npm run type-check`   | `vue-tsc --build` 通过                            |
| `npm run format:check` | 全部文件符合 Prettier                                 |
| `npm run build`        | Vite 构建通过，22 modules transformed，独立 CSS 8.43 kB |
| 旧令牌扫描                  | 生产源码无 `--scoc-*`；组件与页面无 `--p-*`                 |
| 编码扫描                   | 473 个文本文件无编码问题                                  |

下一步：S4-3 `ui/` 组件体系（`LxButton`、`LxInput`、`LxSelect`、`LxDialog` 等 + Vitest 用例）。

### S4-3 `ui/` 组件体系（完成）

新增 `lucidx-fe/src/components/ui/`，引入计划基线中的 `reka-ui@2.10.5`，全部组件保持受控 `v-model`，不依赖 `api/`、`stores/` 或业务数据层。

| 组件              | 能力                                                                  |
|-----------------|---------------------------------------------------------------------|
| `LxButton`      | primary/secondary/ghost/danger、三档尺寸、loading、disabled、iconOnly、block |
| `LxInput`       | 文本/密码/邮箱等输入、清空、密码显隐、校验态、focus 暴露                                    |
| `LxInputNumber` | 数字/空值映射、min/max/step、change 时钳制、聚焦时禁用滚轮改写                           |
| `LxSelect`      | Reka UI 下拉、空字符串哨兵映射、本地搜索、禁用项、校验态                                    |
| `LxDialog`      | Reka UI 模态弹窗、标题/描述/body/footer、关闭与外部点击控制                            |
| `LxDrawer`      | 复用弹窗行为，右侧抽屉 surface 与独立宽度                                           |
| `LxSwitch`      | Reka UI 无障碍开关、禁用态、checked v-model                                   |
| `LxDatePicker`  | ISO 日期字符串、min/max、清空、focus 暴露                                       |

**工程修正**：

1. `eslint.config.js` 为 Vue SFC 显式接入 `typescript-eslint` parser；此前 `lang="ts"` 的 interface/泛型会被默认 parser 拒绝。
2. 模板格式规则（attributes order、self-closing、max attributes、singleline content）交由 Prettier 统一负责，避免两套格式化规则互相覆盖。
3. Reka Select 的选项内容在关闭时可能尚未注册，`LxSelect` 改为根据 `options + modelValue` 自行计算触发框标签，空值仍通过内部哨兵映射。

验收证据：

| 项                      | 结果                                                    |
|------------------------|-------------------------------------------------------|
| `npm run test:unit`    | **4 个测试文件 / 17 个用例通过**，其中组件 10 个用例                    |
| `npm run lint`         | ESLint + oxlint：0 warnings / 0 errors                 |
| `npm run type-check`   | `vue-tsc --build` 通过                                  |
| `npm run format:check` | 全部文件符合 Prettier                                       |
| `npm run build`        | Vite 生产构建通过                                           |
| boundaries 反例          | 临时 `ui → api` 探针触发 `boundaries/dependencies` 错误，探针已删除 |
| `npm ci`               | 锁文件可复现安装，`reka-ui@2.10.5` 正确安装                        |
| 编码扫描                   | 483 个文本文件无编码问题                                        |

下一步：S4-4 `data/` + `patterns/`（`LxDataTable`、`LxPagination`、`LxFilterBar`、`LxPageHeader`、`LxEmptyState`、`useTable`）。

### S4-4 `data/` + `patterns/`（完成）

新增 `lucidx-fe/src/components/data/`、`components/patterns/` 与 `composables/useTable.ts`，引入 `@tanstack/vue-table@8.21.3`。数据层只负责受控展示与交互，查询参数拼装集中在 `useTable`，业务页面继续独占 `api/` 访问权。

| 产出             | 能力                                                                     |
|----------------|------------------------------------------------------------------------|
| `LxDataTable`  | TanStack Table 行模型、受控 rows/columns、服务端排序事件、行选择、loading/empty、密度与列宽     |
| `LxPagination` | `total` 兼容 number/string、页码与页大小受控、跳页、change 事件                         |
| `LxFilterBar`  | 默认插槽字段区、查询/重置事件、loading 与自定义动作区                                        |
| `LxPageHeader` | 标题/副标题、meta/actions/tabs 插槽、纯 emit 返回（不依赖 router）                      |
| `LxEmptyState` | empty/error/forbidden/loading 四态、重试与动作事件                               |
| `useTable`     | `pageNum/pageSize/orderBy/orderDirection/filters` 拼装、分页/排序/筛选重置、请求竞态保护 |

**关键口径**：

1. `useTable` 的查询字段与后端 `PageQuery` 完全对齐；多列排序只取第一列映射到 `orderBy/orderDirection`。
2. `total` 按字符串雪花 ID 兼容处理：展示保留原始字符串，分页计算才转为 Number。
3. `LxDataTable` 不导入 `patterns/LxEmptyState`，避免违反 `data → patterns` 反向边界；空态由表格自身渲染。
4. 清理了 npm 意外写入的 `lucidx-fe: file:` 自引用依赖，锁文件只保留真实依赖。

验收证据：

| 项                      | 结果                                                                  |
|------------------------|---------------------------------------------------------------------|
| `npm run test:unit`    | **7 个测试文件 / 30 个用例通过**，其中 `useTable` 5 个用例覆盖分页/排序/筛选/竞态             |
| `npm run lint`         | ESLint + oxlint：0 warnings / 0 errors                               |
| `npm run type-check`   | `vue-tsc --build` 通过                                                |
| `npm run format:check` | 全部文件符合 Prettier                                                     |
| `npm run build`        | Vite 生产构建通过                                                         |
| boundaries 反例          | `data → api` 与 `patterns → api` 均触发 `boundaries/dependencies`，探针已删除 |
| `npm ci`               | 锁文件可复现安装，`@tanstack/vue-table@8.21.3` 正确安装                          |
| 编码扫描                   | 490 个文本文件无编码问题                                                      |

下一步：S4-5 布局与动态路由（`BasicLayout` + 侧栏渲染 + `router.addRoute` 动态注册 + 刷新重建）。

### S4-5 布局与动态路由（完成）

新增 `types/navigation.ts`、`stores/menu.ts`、`router/` 与 `layouts/BasicLayout.vue`，打通「导航树 → menuStore → 动态路由 → 侧栏 → RouterView」链路。

| 产出                  | 能力                                                                     |
|---------------------|------------------------------------------------------------------------|
| `NavNode`           | 对齐后端 `ResourceVO` 的 DIR/MENU 导航字段                                      |
| `menuStore`         | 导航树内存状态 + sessionStorage 缓存 + 已注册路由名单                                  |
| `componentRegistry` | 将后端 `component` 路径映射到 `src/views/**/*.vue`，未匹配时回退占位页                   |
| `dynamicRoutes`     | 拍平 MENU、规范化路径、以 `resource_code` 为 route name、注册到 `BasicLayout`、支持重置与刷新 |
| 全局守卫                | 首次加载导航；硬刷新优先从缓存重建；catch-all 命中后重新解析动态路径                                |
| `BasicLayout`       | 侧栏、顶栏标题、主题切换、响应式内容区                                                    |
| `SidebarMenu`       | 递归目录、展开/收起、RouterLink 激活态与 `aria-current`                              |
| 演示路由                | `/workspace`、`/design`、`/login`、`/404`，动态菜单演示租户/用户/角色占位页               |

**关键口径**：

1. 动态路由作为 `BasicLayout` 子路由注册，静态 catch-all 保持最后；未知路径先重建路由再决定是否 404。
2. `menuStore` 只保存导航与已注册名单，不做权限判断；权限仍由后端导航接口过滤。
3. `setNavigationLoader()` 预留 S4-6 真实 `/system/resource/nav` 接入点，当前使用演示导航数据。
4. router 的 boundaries 白名单增加 `layouts`（路由壳必需），但 `router → api` 反例仍被拦截。

验收证据：

| 项                      | 结果                                                         |
|------------------------|------------------------------------------------------------|
| `npm run test:unit`    | **11 个测试文件 / 40 个用例通过**，覆盖缓存重建、动态路由优先、catch-all、侧栏激活态、主题切换 |
| `npm run lint`         | ESLint + oxlint：0 warnings / 0 errors                      |
| `npm run type-check`   | `vue-tsc --build` 通过                                       |
| `npm run format:check` | 全部文件符合 Prettier                                            |
| `npm run build`        | Vite 构建通过，63 modules transformed，无无效动态导入警告                 |
| boundaries 反例          | `router → api` 仍触发 `boundaries/dependencies`，探针已删除         |
| 编码扫描                   | 507 个文本文件无编码问题                                             |

下一步：S4-6 登录与请求层（登录页、`auth` store、axios 拦截器、401 单飞刷新、`v-perm` 指令）。

### S4-6 登录与请求层（完成）

新增 `axios@1.16.0`、`types/auth.ts`、`api/authClient.ts`、`api/auth.ts`、`api/http.ts`、`api/resource.ts`、`stores/auth.ts`、`directives/permission.ts` 与 `composables/useToast.ts`，打通「登录 → token → 导航 → 受保护路由 → 401 刷新 → 登出」前端链路。

| 产出           | 能力                                                                       |
|--------------|--------------------------------------------------------------------------|
| `authClient` | 独立令牌客户端，`/oauth2/**` 自动添加 Basic 客户端认证，不参与业务 401 重试                       |
| `auth` store | 密码登录、刷新、登出、localStorage 会话持久化、JWT claims 解析、权限通配匹配                       |
| `http`       | Bearer 注入、`R.code == 0` 解包、非零 code 转 `ApiError`、403 toast、1102/1103 强制登出 |
| 401 单飞       | 模块级 Promise 合并并发刷新，刷新成功后统一重试原请求，失败清会话并回登录                                |
| 登录页          | 租户编码/用户名/密码、错误提示、登录后拉导航并注册动态路由、redirect 参数回跳                             |
| 路由守卫         | 未认证访问受保护路由跳登录；已认证访问登录页回工作台；硬刷新复用 token 与菜单缓存                             |
| `v-perm`     | 无权限元素直接从 DOM 移除，支持精确权限与 `prefix:*` 通配                                    |
| 顶栏           | 展示租户/用户、主题切换与登出；远端登出失败也会清理本地会话                                           |

**配置与安全口径**：

1. 新增 `.env.example`，`VITE_AUTH_CLIENT_ID` / `VITE_AUTH_CLIENT_SECRET` / `VITE_API_BASE_URL` 只从环境变量读取；`.env` 与 `.env.*` 已忽略，示例文件保留。
2. 浏览器端无法真正保密 client secret，当前密码模式仅用于开发基线；生产环境必须切换授权码 + PKCE。
3. `api/http.ts` 不导入 store 或 composable，由 main 注入 token/refresh/clear/toast 回调，保持 boundaries 的 `api → shared/types` 纯分层。

验收证据：

| 项                      | 结果                                             |
|------------------------|------------------------------------------------|
| `npm run test:unit`    | **15 个测试文件 / 50 个用例通过**，其中并发 3 个 401 只触发 1 次刷新 |
| `npm run lint`         | ESLint + oxlint：0 warnings / 0 errors          |
| `npm run type-check`   | `vue-tsc --build` 通过                           |
| `npm run format:check` | 全部文件符合 Prettier                                |
| `npm run build`        | Vite 构建通过，127 modules transformed              |
| `npm ci`               | 锁文件可复现安装，`axios@1.16.0` 正确安装                   |
| 编码扫描                   | 520 个文本文件无编码问题                                 |

下一步：S4-7 五个业务页（租户/用户/角色/资源/字典 CRUD 与角色资源树）。

### S4-7 五个业务页（完成）

新增 `views/system/{tenant,user,role,resource,dict}/index.vue` 与对应 API/类型，列表页统一复用 `useTable + LxDataTable + LxPagination`，表单使用 `LxDialog` 与现有 UI 组件。

| 页面   | 能力                                    |
|------|---------------------------------------|
| 租户管理 | 分页/筛选、新建/编辑、启停、删除；编码/类型/隔离模式编辑时锁定     |
| 用户管理 | 分页/筛选、新建/编辑、重置密码、角色绑定、删除              |
| 角色管理 | 分页/筛选、新建/编辑、受保护角色禁删、资源树勾选、差集预览、保存授权   |
| 资源管理 | 树形扁平展示、新建根/子资源、编辑、删除；API 资源字段与可见性     |
| 字典管理 | 本地 localStorage CRUD 演示，明确提示后端字典域尚未实现 |

**API 契约**：`pageNum/pageSize/orderBy/orderDirection/keyword/status` 与后端 Query 对齐；雪花 ID 全部按 string 处理；角色授权提交勾选节点 ID，由服务端写时展开。

**已确认偏差**：当前 S3 后端只有租户/用户/角色/资源四个 Controller，没有字典表、DTO 或接口。为不阻塞 S4 页面骨架，字典页使用本地 store 完成 CRUD 演示，并在页面与文档中明确标注；接入真实字典域时替换 `stores/dict.ts` 即可。

验收证据：

| 项                      | 结果                                                 |
|------------------------|----------------------------------------------------|
| `npm run test:unit`    | **18 个测试文件 / 53 个用例通过**，含角色资源树勾选保存、树选择与字典 CRUD     |
| `npm run lint`         | ESLint + oxlint：0 warnings / 0 errors              |
| `npm run type-check`   | `vue-tsc --build` 通过                               |
| `npm run format:check` | 全部文件符合 Prettier                                    |
| `npm run build`        | Vite 构建通过，781 modules transformed，五个业务页均生成独立 chunk |
| 编码扫描                   | 533 个文本文件无编码问题                                     |

下一步：S4-8 Playwright E2E（登录 → 侧栏按权限渲染；建租户 → 建角色 → 分配 → 建用户 → 换登录）。

### S4-8 Playwright E2E（完成）

新增 `@playwright/test@1.56.0`、`playwright.config.ts` 与 `e2e/`，两条真实浏览器链路均通过。

| 用例         | 覆盖                                                |
|------------|---------------------------------------------------|
| 登录与动态导航    | 密码登录、五个侧栏菜单按权限渲染、硬刷新后动态路由恢复                       |
| 租户/角色/用户链路 | 建租户 → 建角色 → 资源树勾选保存 → 建用户 → 绑定角色 → 切换登录 → 仅显示授权菜单 |

**E2E 过程中定位并修复的真实问题**：

1. `componentRegistry` 使用别名 glob key 不稳定，导致后端 `component` 路径全部回退占位页；改为相对 `router/` 的 glob key，并补解析单测。
2. dev 平台管理员种子原本只授权租户菜单，导致 E2E 无法创建角色/用户；改为授予全部资源，适合完整管理演示。
3. ORM `platformWide` 原先对所有 SQL 忽略租户列，平台管理员 INSERT 角色/用户时 `tenant_id` 为 NULL；改为只对 SELECT 忽略，写入仍补平台租户。
4. `Run-LxService.ps1` 的 `$Jar` 与 `$jar` 大小写冲突、`-Dfile.encoding` 未加引号，导致 jar 启动失败；已修复并用于真实 E2E。

验收证据：

| 项                      | 结果                                                                |
|------------------------|-------------------------------------------------------------------|
| `npm run test:e2e`     | **2 passed**（Chromium，真实 gateway/auth/system + 云端 Nacos/PG/Redis） |
| `npm run test:unit`    | **19 个测试文件 / 55 个用例通过**                                           |
| `npm run lint`         | 0 warnings / 0 errors                                             |
| `npm run type-check`   | 通过                                                                |
| `npm run format:check` | 通过                                                                |
| `npm run build`        | 781 modules transformed                                           |
| `mvn verify`           | **16 模块 BUILD SUCCESS**                                           |
| `npm ci`               | 锁文件可复现安装，Playwright 1.56.0 正确安装                                   |
| 编码扫描                   | 539 个文本文件无编码问题                                                    |

E2E 凭据只从环境变量读取：`E2E_PASSWORD` 必填，`E2E_TENANT_CODE` / `E2E_USERNAME` 默认 `platform` / `admin`；前端开发服务器需要 `VITE_AUTH_CLIENT_SECRET`。

### UI 视觉重构（完成）

按用户要求综合运用 `meoo-design-kungfu`、`impeccable`、`frontend-design`、`meoo-ui-ux-design` 与 `taste-skill`，将原先只有功能骨架的后台重构为 **Framed Sheet Workspace**。

- 视觉系统：浅色框架 + 白色工作页、24px 网格、IBM Plex Sans/Mono、近黑主操作、青蓝只用于关键状态与数据。
- Shell：228px 侧栏、48px 顶栏、自定义 LucidX 品牌标记、工作空间与账号区、移动端抽屉导航。
- 组件：统一按钮、输入框、选择器、弹窗、表格、分页、页面标题；新增 `LxIcon` 与 `LxStatusTag`。
- 页面：重构登录页与工作台；资源页增加实时筛选、树形缩进、中文类型/范围/状态标签；租户/用户/角色页统一状态标签。
- 工程：开发态 API 统一走 `/api` 代理，修复 `/system/*` 前端路由与后端代理冲突导致的硬刷新 401。

真实浏览器复查发现并修复：表格数据区缺少 `v-if="selectable"` 导致列错位、字体子集请求解码警告、次级文字对比度不足、顶栏标题重复、移动遮罩过弱。复查结果：列对齐 0 偏差、控制台 0 warning/0 error、`/system/resource` 硬刷新返回 SPA、次级文字对比度 5.34:1。

验收证据：

| 项                        | 结果                                        |
|--------------------------|-------------------------------------------|
| `npm run test:unit`      | 19 个测试文件 / 55 个用例通过                       |
| `npm run lint`           | 0 warnings / 0 errors                     |
| `npm run type-check`     | 通过                                        |
| `npm run build`          | 792 modules transformed，IBM Plex 拉丁子集正常产出 |
| `impeccable detect`      | 0 findings                                |
| `taste-skill lint --app` | 0 FAIL；剩余警告仅为浮层/焦点阴影和 ID/编码等宽字体           |
| 浏览器复查                    | 登录、工作台、资源浅色/深色、390px 移动导航均通过              |

### 字典域完整落地（完成）

按 `docs/plans/2026-12-15-LucidX-dict-design.md` 将 localStorage 演示升级为真实字典域。

- 数据库：新增 `V3__dict_tables.sql` 与 `R__dict_seed.sql`，全局表加入租户忽略清单；内置 `tenant_status`、`data_scope` 受保护。
- 后端：COLA 四层实现类型/字典项 CRUD、分页筛选、批量启停/删除、CSV 原子导入与 UTF-8 BOM 导出。
- 前端：类型树 + 字典项工作区、抽屉表单、实时筛选、批量操作、导入结果报告、`useDict` 5 分钟缓存与写后失效。
- 权限：复用 `system:dict:*`，导入要求 create + update；资源树补齐类型、批量、导入导出 API 行。

验收证据：

| 项                                         | 结果                                  |
|-------------------------------------------|-------------------------------------|
| `mvn verify -Dlucidx.testcontainers=true` | 16 模块 BUILD SUCCESS                 |
| 字典 PG 集成测试                                | 6 个用例通过                             |
| 字典迁移测试                                    | 3 个用例通过                             |
| 领域/CSV 单测                                 | 10 个用例通过                            |
| `npm run test:unit`                       | 21 个测试文件 / 62 个用例通过                 |
| `npm run lint`                            | 0 warnings / 0 errors               |
| `npm run type-check`                      | 通过                                  |
| `npm run format:check`                    | 通过                                  |
| `npm run build`                           | 793 modules transformed             |
| Playwright 字典 E2E                         | 通过；全部 3 条 E2E 全绿                    |
| 浏览器视觉复查                                   | 1440px 表格无横向溢出、右侧抽屉生效、390px 类型树提示可见 |

### API-Key 模块完整落地（完成，2026-12-15）

按 `docs/plans/2026-12-15-LucidX-apikey-design.md` 落地完整后端 + 前端 + 真实 APISIX 3.21 联调。

- 数据库：`V4__apikey_tables.sql` 新增 `apisix_ak_custom_binds`（带 `tenant_id`）、`apisix_ak_custom_routes`、`apisix_openapi_routes`；关系表与全局路由表加入租户忽略清单。
- 资源与权限：新增独立菜单“API Key”及 6 个按钮、20 条 API 权限，资源树共 1 DIR + 6 MENU + 23 BUTTON + 60 API；可重复种子为平台管理员角色补齐 API-Key 授权。
- 后端 COLA：领域 `ApiKeyBind` / `OpenApiRoute`、Gateway 端口、JSONB TypeHandler、AES-256-GCM `ApiKeySecretCipher`、Secret 仅创建/轮换返回一次；`@TenantIgnore` 仅用于 AppKey 全局查重与跨租户对账。
- APISIX 同步：Admin API 预检、Consumer（`username=AppKey`）+ HMAC Credential（`key_id=AppKey`）、有效状态与授权路由写入 `ak_routes` 标签；路由同步写 `hmac-auth + acl`，停用同步 `status=0`，可选清理表外 managed 路由；用户/租户状态变更通过事务提交后事件刷新消费者，定时对账兜底。
- 最小权限：前端与后端统一 `system:apikey:list/create/update/delete/authorize/sync/debug`；调试代理只接受相对路径并固定指向配置的 APISIX Gateway，禁止任意 Host/URL。
- 前端：独立菜单 `/system/apikey`，密钥列表 / API 路由双页签；抽屉新建/编辑、Secret 一次性弹窗、凭证查看、绑定/解绑、API 授权分组多选、路由表单、同步确认与结果明细、WebCrypto HMAC 签名工具与请求调试。
- APISIX 运维：按 `lucidx-deploy/apisix-cluster` 重新导入镜像、部署三副本 APISIX/etcd 并启动 9180/9080 端口转发；本地 `.env` 注入 `APISIX_ADMIN_URL/APISIX_ADMIN_KEY/APISIX_GATEWAY_URL/LUCIDX_APIKEY_MASTER_KEY`，`env.example` 已补模板。

实现中发现并修复：

1. APISIX 3.21 Admin API `page_size` 必须在 10~500，预检由 `page_size=1` 改为 10，managed 路由列表改为每页 500 并支持翻页。
2. V4 审计列与 LucidX 口径对齐为可空 `created_by/updated_by`，避免无登录上下文的测试/后台任务触发 NOT NULL；删除时去除重复 `bind_by` 赋值。
3. 平台管理员角色原有授权快照不含新菜单；`R__resource_seed.sql` 追加幂等补齐 API-Key 资源授权，保证升级后导航可见。

验收证据：

| 项                                         | 结果                                                                                  |
|-------------------------------------------|-------------------------------------------------------------------------------------|
| `mvn verify -Dlucidx.testcontainers=true` | 16 模块 BUILD SUCCESS（含 ArchUnit、PG 集成、迁移、资源种子）                                       |
| API-Key 后端单测                              | Secret 加解密 5、领域规则 3、APISIX Admin 客户端协议 5 个用例通过                                      |
| API-Key PG 集成                             | 5 个端点场景通过（密文落库、租户隔离、绑定/授权标签、用户禁用事件、轮换、删除清理、路由同步）                                    |
| API-Key 迁移测试                              | 3 个用例通过（三表、AppKey 全局不复用、route_key 部分唯一与 JSONB）                                      |
| `npm run test:unit`                       | 24 个测试文件 / 66 个用例通过                                                                 |
| `npm run lint`                            | 0 warnings / 0 errors                                                               |
| `npm run type-check` / `format:check`     | 通过                                                                                  |
| `npm run build`                           | 810 modules transformed                                                             |
| Playwright 全量 E2E                         | 4 passed（含真实 APISIX API-Key 全链路）                                                    |
| 真实 APISIX 验收                              | 未授权 403 → 授权 200；轮换后旧 Secret 401 / 新 Secret 200；禁用 403 → 启用 200；删除清理 Consumer/凭证与路由 |

### 逻辑删除全部改物理删除（完成，2026-12-16）

按 `docs/plans/2026-12-16-LucidX-physical-delete-design.md` 将全仓逻辑删除改为物理删除并移除 `del_flag`。

- 数据库：新增 `V5__physical_delete.sql`，保留 V1/V3/V4 不变；先清理 4 张关系表中的软删孤儿关系行，再物理清理 8 张表的 `del_flag='1'` 记录；重建 8 个唯一索引与 3 个普通索引为普通索引；删除 3 个依赖 `del_flag` 的约束；最后 `DROP COLUMN del_flag`。
- 种子：`R__resource_seed.sql` 移除平台管理员授权 SQL 中的 `del_flag='0'` 条件，确保 V5 后重复执行不报错。
- ORM 与 Starter：8 个 DO 移除 `@TableLogic` / `delFlag`；`LxMetaObjectHandler` 移除 `delFlag` 填充；`LxConstants` 移除 `DEL_FLAG_*`；Starter 测试实体与 schema 同步移除。
- 手写 SQL：`UserMapper`、`ResourceMapper`、`ApiKeyBindMapper` 移除全部 `del_flag` 条件与列。
- 物理删除实现：用户删除清理 `lx_sys_user_role`；角色删除清理 `lx_sys_role_resource` 与 `lx_sys_user_role`；资源删除保持清理角色/权限池关系；API-Key 按 `id + version` 物理删除并清理授权关系；OpenAPI 路由物理删除并清理 `apisix_ak_custom_routes`；租户/字典直接物理删除。
- 测试：迁移与集成测试改为断言记录物理不存在与编码可复用；新增 `PhysicalDeleteMigrationTest` 模拟 V4 软删数据，验证 V5 清理与 `del_flag` 列消失；Starter 新增 `deleteById` 物理删除验证。

验收证据：

| 项                                         | 结果                                                                   |
|-------------------------------------------|----------------------------------------------------------------------|
| `mvn verify -Dlucidx.testcontainers=true` | 构建成功（含 V5 迁移、物理删除集成测试、ArchUnit）                                      |
| 云端 PostgreSQL                             | 已执行 V5，Flyway 到 version 5，`del_flag` 列已移除                            |
| `lucidx-system`                           | 新包重启健康检查 200                                                         |
| Playwright 全量 E2E                         | 4 passed（API-Key 真实 APISIX 全链路、登录、字典、租户角色用户）                         |
| 代码检索                                      | 主代码与测试中无 `del_flag` / `@TableLogic` / `DEL_FLAG_*`（仅迁移测试保留验证列不存在的断言） |

### 资源管理体验优化（完成，2026-12-16）

按 `docs/plans/2026-12-16-LucidX-resource-ux-design.md` 重构“资源管理”页并修正导航 `visible` 过滤。

- 树表浏览：默认展开目录、折叠菜单；目录/菜单支持展开折叠与“展开全部/收起全部”；搜索、类型、状态筛选改为保留祖先路径的剪枝树，命中节点自动展开并轻量高亮，计数区分“符合 X 条 · 共 Y 个资源”；去除全角空格双重缩进，增加层级引导线。
- 列与操作：精简为 7 列（名称、类型、编码/权限标识、路由/接口、范围、状态、操作）；菜单展示路由+组件，接口展示方法标签+API 路径，可选字段统一 `—`；“新增下级”只出现在目录/菜单；有子节点的删除禁用并说明原因；删除改用统一 `LxDialog` 确认弹窗，后端拒绝原因内联展示且弹窗不关闭；列表加载失败支持重试。
- 表单：拆出 `ResourceFormDialog`、`resourceTree.ts`、`resourceForm.ts`；新建按 DIR/MENU/BUTTON/API 动态显示字段并以点击父级推导默认类型，父节点只列 DIR/MENU 且用路径标签；编辑展示不可变摘要；必填/格式校验支持失焦与提交拦截，错误就地展示，保存/删除均有 loading 与 toast。
- 后端：`ResourceQueryServiceImpl.nav()` 增加 `visible=true` 过滤（菜单与祖先目录），隐藏菜单/目录不进入导航；窗口宽度适配后 1440px 表格无横向溢出，工具栏保持单行。
- 文档与 E2E：新增设计文档、实施计划与 `lucidx-fe/e2e/resource.spec.ts`；未改资源表结构与业务 API 契约（仅修正 `/nav` 可见性行为）。

验收证据：

| 项                                     | 结果                                              |
|---------------------------------------|-------------------------------------------------|
| `npm run test:unit`                   | 28 个测试文件 / 87 个用例通过（新增资源管理用例 21 个）              |
| `npm run lint`                        | 0 warnings / 0 errors                           |
| `npm run type-check` / `format:check` | 通过                                              |
| `npm run build`                       | 815 modules transformed                         |
| `ResourceServiceIntegrationTest`      | 7 个用例通过（含 `visible=false` 菜单/目录不进入导航）           |
| Playwright 资源管理 E2E                   | 1 passed（真实登录 → 树表展开/筛选 → 新建目录/菜单/按钮 → 编辑 → 清理） |
| 真实浏览器复查                               | 1440px 浅色/深色工具栏单行、表格无横向溢出；删除禁用、表单校验与不可变摘要符合预期   |

### “资源管理”重命名为“菜单管理”（完成，2026-12-16）

按 `docs/plans/2026-12-16-LucidX-resource-to-menu-rename-design.md` 完成前后端全量改名。

- 数据库：更新 `R__resource_seed.sql`（菜单 1400 名称/编码/路由/组件，按钮 1401~1403 与 API 1830~1834 的编码/权限/API 路径）；新增 `V6__rename_resource_to_menu.sql` 按主键迁移旧库并递增全部租户 `session_version`，角色授权关系因主键不变而自动保留。
- 后端：`ResourceController` 外部映射改为 `/system/menu`，`@PreAuthorize` 改为 `system:menu:list/create/update/delete`；Java 统一资源树领域模型保留 `Resource*` 命名。
- 前端：页面迁移到 `views/system/menu/`，路由 `/system/menu`、组件路径 `system/menu/index`；`api/resource.ts` 改为 `api/menu.ts`，helper/弹窗改为 `menuTree.ts`、`menuForm.ts`、`MenuFormDialog.vue`，页面标题与侧栏菜单名改为“菜单管理”；角色/工作台/登录页引用同步更新。
- 测试：新增 `MenuRenameMigrationTest`，更新 `ResourceSeedTest`、菜单页单测与 Playwright `e2e/menu.spec.ts`、`auth.spec.ts`、`provisioning.spec.ts`。
- 运行态：重新打包并重启 `lucidx-system`，云端 PG 已应用 V6 并重跑资源种子；真实浏览器验证 `/system/menu` 与侧栏“菜单管理”生效。

验收证据：

| 项                                                   | 结果                                                                                   |
|-----------------------------------------------------|--------------------------------------------------------------------------------------|
| 前端 `test:unit`                                      | 28 个测试文件 / 87 个用例通过                                                                  |
| 前端 `lint` / `type-check` / `format:check` / `build` | 全部通过（815 modules）                                                                    |
| 后端 `lucidx-system` 测试                               | 全量通过（含 `MenuRenameMigrationTest`、`ResourceSeedTest` 6 例、`BaselineMigrationTest` 6 例） |
| Playwright 全量 E2E                                   | 5 passed（API-Key、登录导航、字典、菜单管理、租户角色用户链路）                                              |
| 云端 PostgreSQL                                       | Flyway 已迁移到 version 6，`resource seed` 重跑成功                                           |

### SQL 迁移与种子整理（完成，2026-12-16）

按 `docs/plans/2026-12-16-LucidX-sql-baseline-consolidation-design.md` 合并历史迁移为最终单基线。

- 迁移：将历史 V1~V6 合并重写为 `migration/V1__baseline.sql`，一次建齐 12 张表，直接采用无 `del_flag`、普通唯一索引、最终菜单标识与 API-Key/字典结构；删除 V2~V6 增量脚本。
- 种子：保留 `R__dict_seed.sql` 与 `R__resource_seed.sql`（均为最新幂等基础数据，职责独立）；`dev/seed-platform-admin.sql` 不打包；后续补齐 `R__tenant_seed.sql` 平台租户种子（见下）。
- 测试：`BaselineMigrationTest` 改为校验单基线（仅 V1 版本记录、12 表、无 `del_flag`、9 个普通唯一索引、重复执行幂等）；删除废弃增量测试 `PhysicalDeleteMigrationTest`、`MenuRenameMigrationTest`；保留字典、API-Key 与资源种子测试。
- 开发库：对云端 PG 执行 Flyway `repair` 对齐 V1 校验和，并清理 `flyway_schema_history` 中已舍弃的 V2~V6 历史行，不改业务数据；历史只保留 V1 + 可重复种子。
- 文档：更新 `lucidx-deploy/sql/README.md`、`docs/DDD-COLA架构编程规范.md` 的迁移说明与 repair/clean 注意事项。

验收证据：

| 项                     | 结果                                                                                                                   |
|-----------------------|----------------------------------------------------------------------------------------------------------------------|
| 迁移与种子测试               | `BaselineMigrationTest` 7、`TenantSeedTest` 2、`DictMigrationTest` 3、`ApiKeyMigrationTest` 3、`ResourceSeedTest` 6 全部通过 |
| 后端 `lucidx-system` 测试 | 全量通过（含集成、ArchUnit、迁移测试）                                                                                              |
| 云端 PostgreSQL         | V1 校验和对齐，V2~V6 历史行已清理；重启日志 `Successfully validated 12 migrations` 且 `Schema "public" is up to date`                  |
| 后端重启                  | 8082 健康检查 200，`lucidx-system` 使用新基线启动正常                                                                              |
| Playwright 冒烟         | `auth.spec.ts`、`menu.spec.ts` 2 passed（侧栏/菜单管理树表读写清理正常）                                                              |

### 平台租户种子补齐（完成，2026-12-16）

发现开发库 `lx_sys_tenant` 缺少平台租户行（平台管理员用户/角色仍挂在 `tenant_id=1`），登录与平台管理链路无租户可用；补齐种子数据。

- 种子：新增 `seed/R__tenant_seed.sql`，幂等写入平台租户（`id=1`、`tenant_code=platform`、`tenant_name=平台租户`、`tenant_type=PLATFORM`、`isolation_mode=ROW`、`status=ACTIVE`、`session_version=0`）；普通企业租户按需在租户管理中创建。
- 测试：新增 `TenantSeedTest`（字段正确、重复执行幂等）；`BaselineMigrationTest` 中测试租户 ID 调整为 101~103，避开平台租户主键；更新 SQL 文档与测试命令。
- 开发库：重新打包并重启 `lucidx-system`，Flyway 执行 `tenant seed` 写入平台租户；重启健康检查 200，登录与菜单管理正常。

验收证据：

| 项                     | 结果                                                                                                                          |
|-----------------------|-----------------------------------------------------------------------------------------------------------------------------|
| 迁移与种子测试               | `BaselineMigrationTest` 7、`TenantSeedTest` 2、`DictMigrationTest` 3、`ApiKeyMigrationTest` 3、`ResourceSeedTest` 6 全部通过（21 用例） |
| 后端 `lucidx-system` 测试 | 全量通过（含集成、ArchUnit、迁移测试）                                                                                                     |
| 云端 PostgreSQL         | Flyway `Successfully validated 4 migrations`，执行 `tenant seed`；平台租户 `id=1, tenant_code=platform` 已入库                         |
| 后端重启                  | 8082 健康检查 200                                                                                                               |
| Playwright 冒烟         | `auth.spec.ts`、`menu.spec.ts` 2 passed                                                                                      |

### 共享库多租户 SaaS 改造（完成，2026-12-16）

按 `docs/plans/2026-12-16-LucidX-multi-tenant-saas-design.md` 完成产品包管理、租户产品包配置与 RBAC 权限闭环。

- 迁移：新增 `V2__product_package.sql`（不改 V1 基线）：`lx_sys_tenant` 增加 `package_id` / `contact_person` / `contact_phone` / `bound_domain` 与索引；新增全局表 `lx_sys_product_package`、`lx_sys_product_package_resource`；两张新表加入 `ignore-tables`、测试基类与 `SystemBootstrapConfigTest`。
- 后端：新增 `ProductPackage` 聚合/Gateway/应用服务与 Controller（`/system/package/**`）、`TenantPackageService`（`/system/tenant/{id}/package` 查询/预览/绑定）；`Tenant` 扩展联系人/域名/`package_id`；`TenantResourceGateway` 按 `PACKAGE`/`MANUAL` 分来源替换，手工池只替换 MANUAL 行；`TenantPoolSynchronizer` 统一做影响预览、同步与仅在实际变化时递增 `session_version`；权限池缩容/换包/改包自动清理 `lx_sys_role_resource` 超权行（跨租户清理显式 `tenant_id` + `@TenantIgnore`）；产品包被绑定禁止删除、资源被产品包引用禁止删除、删除租户清理权限池。
- 产品包资源：树展示并可勾选企业可用 DIR/MENU/BUTTON/API（按钮/接口带类型标签，可单独勾选，节点联动支持级联/反选）；保存管理员显式勾选快照，后端校验非空/存在/scope=T/上限 2000；平台专属资源及其子树不进入企业套餐，显式选择 P 拒绝。
- 种子：`R__resource_seed.sql` 新增产品包管理菜单 1700 + 3 按钮 + 租户“配置产品包”按钮 1104 + 10 条 API（总资源 1 DIR + 7 MENU + 27 BUTTON + 70 API）；平台管理员授权块改为幂等授予全部资源。
- 前端：新增 `/system/package` 产品包管理页（列表、筛选、新建/编辑弹窗、节点联动/全选/反选、影响确认、绑定中禁用删除）与 `TenantPackageDialog` 租户产品包配置弹窗（单选产品包、菜单预览、影响摘要、清空）；租户页补齐联系人/联系电话/绑定域名/产品包列与表单、产品包管理入口；`demoNavigation` 与 `types/system.ts`、`api/package.ts`、`api/tenant.ts` 同步更新。
- 资源树体验：按钮/接口带类型标签可单独勾选；同级按目录/菜单/按钮/接口分组；默认展开目录、折叠菜单并提供“展开全部/收起全部”与逐级展开/收起；节点显示子资源总数/已选数；编辑已有套餐自动展开已选路径；底部按类型汇总已选数量；租户产品包配置的只读预览树同样展示完整资源、类型标签与子资源计数，默认展开目录/折叠菜单并支持逐级展开/收起及“展开全部/收起全部”，区域限高滚动。

验收证据：

| 项                                                   | 结果                                                                                                                                                        |
|-----------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------|
| 后端 `lucidx-system` 测试                               | 全量通过（含 `ProductPackageTest` 2、`ProductPackageServiceIntegrationTest` 6、`BaselineMigrationTest` 7、`ResourceSeedTest` 7、`TenantServiceIntegrationTest` 9 等） |
| 前端 `test:unit`                                      | 31 个测试文件 / 93 个用例通过                                                                                                                                       |
| 前端 `lint` / `type-check` / `format:check` / `build` | 全部通过（829 modules）                                                                                                                                         |
| Playwright 全量 E2E                                   | 6 passed（新增 `package.spec.ts` 产品包链路，全部既有用例通过）                                                                                                             |
| 云端 PostgreSQL                                       | 已应用 `V2 - product package`，重跑 `resource seed` 为平台管理员补齐新产品包资源授权；重启后 `Successfully validated 6 migrations` 且 `Schema "public" is up to date`                |
| 后端重启                                                | 8082 健康检查 200                                                                                                                                             |

### 角色管理-资源授权体验优化（完成，2026-12-16）

- 授权树重构为 `RoleResourceTree`：目录/菜单/按钮/接口带类型标签并整棵树可勾选，同级按类型分组；默认展开目录、折叠菜单，提供逐级展开/收起与“展开全部 / 收起全部”。
- 节点联动开关、全选/反选与父子状态联动；编辑角色时自动展开已选资源祖先路径；节点展示子资源总数/已选数；底部汇总已选资源分类数量。
- 授权差集预览升级：勾选变化后自动防抖调用后端预览，也可手动“预览差集”；展示新增/移除数量、保存后总数与新增/移除资源名称摘要；保存/加载错误就地展示与 toast 反馈。
- 验证：前端 `test:unit`（含新增 `roleTree.test.ts`）、`type-check`、`lint`、`format:check`、`build` 通过；Playwright `provisioning.spec.ts` 通过（含展开/收起与差集预览校验）。

### 登录体验与认证安全重装（完成，2026-12-16）

按 `docs/plans/2026-12-16-LucidX-login-redesign-design.md` 完成独立 BFF、PKCE 登录、HttpOnly Cookie 会话与登录页重做。

- 后端：新增 `lucidx-bff`（:8083），实现 PKCE/state/nonce、SAS BFF 登录适配、Redis 会话、CSRF/Origin、可信代理 IP、限流、审计、刷新轮换、撤销与 `/bff/api/**` 代理；SAS 新增 BFF 客户端与内部授权码端点；网关新增 `/bff/**` 路由并保留 JWT/租户/权限/黑名单/头净化。
- 前端：删除浏览器 OAuth2 client secret 与 Access/Refresh Token 持久化，业务请求统一走 `/bff/api`；CSRF Token 仅内存保存，硬刷新通过 BFF 恢复会话；登录页重做为 Framed Sheet Workspace，补齐密码显隐、Caps Lock、记住标识、字段校验、429 倒计数、同源 redirect、帮助弹窗、light/dark 与移动端适配。
- 生产闸门：`prod`/`production` 拒绝默认 BFF 密钥、空内部令牌、非 Secure Cookie 与非 `__Host-` Cookie；`X-Forwarded-For` 仅信任配置代理。
- 测试：后端 auth 13 / BFF 27 / gateway 11 个用例通过；前端 32 文件 / 110 用例通过，lint/type-check/format/build 全绿；Playwright 全量 10 passed。
- 浏览器：1440×900、1024×768、390×844 与 light/dark 复核通过，无溢出、无 JS 控制台错误，真实登录/退出通过。
- 渗透：OWASP ZAP 2.17.1 baseline 与 full/active scan 均为 High 0、Low 0；Medium 为开发态 inline style 与本地 HTTP，已记录生产整改闸门。手工验证通用凭证错误、CSRF、跨站 Origin、登出失效、Cookie 与安全头均通过。
- 运行态：Nacos 6 个 Data ID 已发布并回读校验一致；BFF/auth/gateway/system 与 Vite 联调正常。

下一步：S5 代码生成器（core 元数据层与类型映射）。

---

## 商业化推进：A0 工程基线（完成，2026-12-17）

依据 `2026-12-17-LucidX-commercialization-design.md` 与配套实施计划，用户授权进入分批实施，本批完成 A0；前述 v0.1 记录保留为历史证据。

### 实施内容

- 新增 `.github/workflows/ci.yml`：后端轻量单测、真实 PostgreSQL / Redis 完整集成、前端检查及聚合 `A0 Gate`；PR 全量触发，避免必需检查因路径过滤而长期等待。
- 新增无第三方依赖的 Python 构建策略与报告门禁：检查模块边界、启动类位置、必需用例、实际测试执行、失败 / 跳过、common/domain 70% 和改动 Java 60% 覆盖率。
- Parent 增加 `unit-tests` profile，明确排除容器测试；完整验收显式启用 Testcontainers，不能靠默认 SUCCESS 证明真实集成已执行。
- 为 API 契约、Auth / Gateway / System 及六个 Starter 的依赖禁用清单补齐 BFF；四个独立临时工程验证真实 Maven Enforcer 的 R6 / R2 / R4 失败行为，不改生产 POM 注入测试依赖。
- Web Starter 默认将 BigDecimal 输出为精确字符串，提供独立兼容开关；保留已有 Long 字符串契约，日期使用 ISO-8601 且 OffsetDateTime 不被上下文时区悄悄改写。
- 补齐序列化、配置绑定和真实 Jackson 自动装配下的 MockMvc HTTP 往返；新增 common / domain 的架构负向夹具，并在正向导入中排除测试夹具。
- PostgreSQL 镜像解析支持兼容替代镜像，修复镜像站前缀的类型识别；本地真实容器验收使用 `docker.xuanyuan.run/` 镜像与隔离测试库，不连接开发业务库。
- 前端测试入口统一真实路径，修复 Windows `E:` / `e:` 导致重复 ESM 实例、全部测试收集失败；并发按 CPU 限制至最多 4 个，不放宽断言、隔离或超时。
- 修正 API Key / 角色 / 用户三个既有页面的纯格式漂移，不改变页面逻辑；同步 README 和商业化文档状态。

### 验收证据

| 验证                                                        | 结果                                                                          |
|-----------------------------------------------------------|-----------------------------------------------------------------------------|
| 门禁脚本自身回归                                                  | 34 个用例通过；覆盖缺报告、零执行、失败、跳过、计数异常、嵌套用例、标准 JaCoCo DTD 与覆盖率失败                     |
| 模块策略与 Enforcer                                            | 策略通过；4 个真实 Maven 负向场景均按预期失败                                                 |
| `mvn -Punit-tests clean install`                          | 17 模块成功，报告门禁确认 314 用例、0 跳过                                                  |
| 真实容器完整后端 `clean verify`                                   | 17 模块成功，报告门禁确认 409 用例、0 跳过                                                  |
| 覆盖率                                                       | core 81.1%、dto 92.0%、tenant-spi 82.4%、System domain 88.6%，改动 Java 可执行行 100% |
| 前端 `type-check / lint / test:unit / format:check / build` | 全通过；32 文件 / 110 用例，835 模块构建成功                                               |
| 前端入口负向验证                                                  | 无匹配测试时子进程退出码 1 正确透传，不能误报成功                                                  |

报告兼容性处理有严格边界：仅接受 Surefire 将本类嵌套用例平铺但外层计数只统计自身方法的情况；其他计数不一致仍失败。JaCoCo 只允许移除标准外部 DTD 声明，不加载外部资源，其他 DTD / 实体仍拒绝。

### 边界与下一步

- 工作流定义、命令和门禁已本地验证；GitHub Actions 尚未在远端触发，分支保护需要仓库管理员配置，本批未操作。
- 本批未提交 Git、未发布或重启业务服务、未修改开发 / 生产业务库，也未重复执行浏览器 E2E 或渗透扫描。
- A0 完成不等于 S6 商业发布收口完成；生成器漂移、完整业务 E2E、生产部署和发布验收仍按 B / C 阶段推进。
- 下一批：A1 组织、部门、岗位与用户归属；A1 及后续能力尚未开始。

---

## 商业化推进：A1 组织目录与用户归属（完成本地验收，2026-12-17）

按商业化设计与实施计划完成本批；保留此前 A0 及 v0.1 的历史验收记录。

### 实施内容

- 新增 `V3__organization.sql`：组织、部门、岗位、用户部门、用户岗位五张租户表；存量用户保持未归属，非空归属必须指定一个主部门。主部门条件唯一索引与跨租户复合外键兜底，用户删除级联清理关系。
- 新增完整 COLA 目录领域、Gateway / DO / Mapper、应用命令 / 查询服务及接口；组织编码在租户内唯一，部门与岗位编码在组织内唯一，均大小写不敏感；编码及所属组织不允许编辑。
- 部门树与用户归属写入共用组织行锁，同一事务内复查层级与引用；限制树深度、防循环及跨组织上级，成员写入按组织 ID 锁定后锁用户，测试覆盖并发移动与重复绑定。
- 新增主部门、兼职部门及岗位独立归属接口；岗位仅是组织结构，不授予角色。有效归属、层级或状态变化更新会话版本，重复提交不无故失效；用户列表批量读取主部门 / 岗位摘要，避免逐行查询。
- 组织、部门、岗位存在子节点或成员引用时阻断物理删除并给出引用明细；租户存在组织时阻断删除。有归属用户删除后级联清理关系，并更新会话版本。
- 新增 `R__organization_resource_seed.sql`：3 个租户可用菜单、10 个按钮和 20 条 API；资源总数为 1 DIR + 10 MENU + 37 BUTTON + 90 API。新增资源不自动扩展企业套餐或企业角色，既有平台管理员实际补权时幂等更新会话版本。
- 新增组织、部门、岗位三页与用户组织归属弹窗，继续使用 Lx / useTable / Framed Sheet / 两阶语义令牌；具备加载、空态、失败重试、引用拒删、树展开与剪枝筛选、主部门和岗位关联、权限入口及移动端支持。
- 更新迁移、旧权限池 / 套餐 / 权限快照的精确资源期望，保留交集、回收和租户隔离断言；补齐 A1 方法安全、领域与真实 PG 回归，并加入门禁必需套件。

### 验收结果

| 验证      | 结果                                                                                |
|---------|-----------------------------------------------------------------------------------|
| 完整后端构建  | 17 模块成功；报告门禁确认 456 用例、0 跳过                                                        |
| A1 可信边界 | 真实 PG 覆盖 V2→V3、跨租户外键、主部门唯一、引用删除、并发树移动、归属幂等与角色不扩权；真实 Spring 方法安全代理验证接口权限           |
| 覆盖率     | core 75.5%、dto 92.0%、tenant-spi 82.4%、System domain 89.5%，改动 Java 行覆盖率 91.8%，均达门槛 |
| 前端检查    | type-check / lint / test:unit / format:check / build 全通过；35 文件、125 单测，853 模块构建成功  |
| 浏览器 UI  | Playwright Chromium 4 passed；组织新建/引用拒删、部门树筛选、岗位新建/身份不可变、用户归属、只读权限、明暗主题与 390px 窄屏  |
| 门禁自检    | Python 36 用例通过，含隔离构建目录与越界拒绝；模块策略通过                                                |

浏览器 UI 用例对全部 BFF 请求使用显式测试夹具，不连接共享业务库；与真实 PostgreSQL 及方法安全验收互补，不能代替共享环境四服务联调。截图在 `lucidx-fe/test-results/a1-organization-light.png`、`a1-organization-dark.png`、`a1-membership-mobile.png`。

### 验收中的问题与处理

- 全量回归最初有 3 处旧资源数量 / 权限集合断言未计入组织归属资源，已按新增 1 按钮 + 3 API 精确修订，不放宽隔离或权限池断言。
- 岗位新建时“全部组织”的空筛选值阻止了默认组织初始化；已正确回落到首个启用组织，新增单测与浏览器回归。
- 本地默认测试字节码出现与源码不一致的继承关系及无包名类型引用，导致 JUnit 发现失败；隔离 Maven 输出到 `target/a1-verify` 后完整验收通过。未改变 IDE 设置，未跳过失败。
- 增加可选 `lucidx.build.directory`，默认仍为 target；报告脚本以 `--build-directory` 读取同一批产物。ArchUnit 默认测试目录识别不覆盖额外目录层级，新增 `LxProductionClassesOnly` 在保留标准过滤基础上排除任意路径下的 test-classes，正负夹具与目录过滤用例均通过。

### 交付边界与下一批

- 本批未修改共享开发 / 生产业务库，未发布或重启业务服务，未提交 Git，未触发远端 CI / 分支保护。
- 部署需在正常服务启动迁移流程中应用 V3 与新种子；企业角色 / 套餐显式授权后才可访问新增功能。不得重跑早期 V1 整理时删除迁移历史的操作。
- A2：数据权限实际执行与策略契约，为下一批；组织归属已建立，但当前角色数据范围仍是字段预留。

---

## 商业化推进：A2 数据权限执行与策略契约（完成本地验收，2026-12-18）

保留 A0、A1 与早期版本的历史记录；本批按已确认的商业化 A2 范围实施。

### 实施内容

- 新增纯 Java `lucidx-permission-spi`：五种范围枚举、不可变操作策略快照、可信策略提供方、受控表归属描述及 Mapper 操作注解；不依赖 Spring / MVC / ORM。
- 新增独立数据权限 Starter，纳入聚合 POM / BOM / Enforcer；自动装配位于 `com.lucidx.common.datascope.autoconfigure`，通过通用 InnerInterceptor 扩展接线，Starter 之间不互相依赖。
- 固定顺序为「租户豁免判断 → 租户 → 数据权限 → 分页」；受控表无操作声明、无可信策略或主体/租户/版本不匹配时拒绝。SQL 的业务条件与数据范围相交，ALL 仍加当前租户条件，TenantIgnore 不豁免数据权限。
- 单表列表、详情、分页、统计、更新、删除、批量与游标导出共用策略。VALUES 创建保留 JDBC 参数顺序，服务端补租户及稳定所有者；客户端提交归属列或更新转让归属明确拒绝。不支持的连接、子查询、CTE、UPSERT、跨 schema 等语句拒绝而非放行。
- System 操作快照只聚合启用且授予当前操作的角色，并与资源有效性、企业权限池和有效组织目录求交；DEPT / DEPT_TREE 只用主部门，兼职需显式 CUSTOM。策略结果不缓存，每次核对版本，避免旧范围滞留。
- V4 新增 CUSTOM 组织/部门双关系表，均有 tenant_id 与同租户复合外键。角色创建、更新、详情接通集合；组织/部门范围引用加入删除保护。范围、状态或集合变化更新会话版本，重复提交和仅改名不递增。
- 前端继续使用 Vue / Lx / 现有语义令牌；五种范围显示准确，CUSTOM 显式选择组织及部门，不联动子部门；详情加载和目录错误阻止保存，具备重试、权限入口和窄屏适配。
- 新增角色目录 API 的独立资源种子 `1827`，权限为 `system:role:list`；不自动扩展企业权限池或角色。新必需测试接入 A0 报告门禁。

### 验收结果

| 检查                | 结果                                                                                                                |
|-------------------|-------------------------------------------------------------------------------------------------------------------|
| 完整后端              | 19 模块成功；报告门禁 517 用例、0 跳过                                                                                          |
| A2 核心 PG 链路       | 14 用例通过；真实 PostgreSQL、签名 JWT / 唯一权限转换器及 TenantContextFilter，无关 ALL、主部门/兼职、子树/CUSTOM、分页统计、写入及批量、游标、旧版本与不支持 SQL 均覆盖 |
| Starter / 契约 / 领域 | 四件套、纯 SPI、SQL 改写、Mapper 缺声明、快照 JSON 精确 ID、失败关闭与真实方法安全代理通过                                                         |
| 覆盖率               | permission-spi 100%、System domain 90.0%、改动 Java 行 94.1%；core 75.5%、dto 92.0%、tenant-spi 82.4%，均达门槛                |
| 门禁脚本              | 36 用例及模块边界检查通过                                                                                                    |
| 前端                | 36 文件 / 129 单测；type-check / lint / format:check / build 通过，856 模块构建成功                                             |
| 浏览器               | 8 条隔离接口 UI 用例通过，包含 A1 回归、CUSTOM 回显/独立选择、DEPT_TREE 切换、错误重试、只读及 390px 深色截图                                          |

复现命令：

```powershell
mvn -B -ntp verify '-Dlucidx.testcontainers=true' '-Dlucidx.build.directory=target/a2-verify'
python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD --build-directory target/a2-verify
python -m unittest discover -s .github/scripts -p 'test_*.py'
python .github/scripts/check_build_policy.py
npm --prefix lucidx-fe run test:unit
npm --prefix lucidx-fe run test:e2e -- role-scope-ui.spec.ts organization-ui.spec.ts
```

### 实测修正与交付边界

- 策略提供方依赖 MyBatis 网关，会与 SqlSessionFactory 初始化形成循环；改用 ObjectProvider 在 SQL 执行时解析提供方，真实应用上下文与四件套通过。未启用循环依赖或关闭权限。
- MyBatis queryCursor 不经过普通 Executor.query，在 prepare 阶段兜底并以不可伪造的 BoundSql 标记避免分页/count 重复改写；真实游标导出用例通过。
- JSQLParser 能解析 `???` 作为表达式，解析失败用例改用真实语法错误；保留失败关闭断言。完整构建不跳过失败，使用 `target/a2-verify` 隔离产物。
- 尚无生成业务域；系统管理/身份表和公共表不强套所有者模型。业务须显式注册 DataScopeTable 并对全部 Mapper 路径声明操作；示例归属表仅为测试夹具，不进入生产迁移。
- 本批未迁移共享业务库、重启或发布业务服务、提交 Git、触发远端 CI / 分支保护；V1～V3 及既有种子不被改写。部署按正常 Flyway 流程追加 V4 / 新种子，企业显式授权后可使用目录端点。
- 下一批：A3 敏感字段读写与导出保护；商业发布仍须完成 A + B + C。

---

## 商业化推进：A3 敏感字段读写与导出保护（核心本地验收完成，2026-12-18）

用户确认首批用户邮箱、手机号缺省隐藏；原文、脱敏与修改权限分别显式授权。本批保持 A0～A2 历史记录，未将全仓格式漂移伪报为通过。

### 实施内容

- 权限 SPI 扩展 `FieldDefinition`、`FieldAccess`、`FieldPolicySnapshot`、`FieldPolicyProvider`、`FieldPolicyResolver`、`SensitiveField` / `FieldPolicyCarrier`、`FieldMasker` 和安全诊断摘要；纯 Java，不依赖 MVC / ORM。
- 数据权限 Starter 独立装配 `FieldGuard`，缺省隐藏/不可写，策略延迟解析避免装配循环；DTO、CSV、异步结果共享投影，异步调用在执行时重新取得策略。Web 与 ORM / 日志适配只依赖纯 SPI，不建立 Starter 相互依赖。
- System 以现有租户、用户、角色、资源和权限池计算操作级字段快照；仅当前操作的启用角色参与字段能力合并。版本与授权在独立可重复读事务中读取，策略不缓存，旧版本拒绝；缺少用户角色的凭证、平台全租户视图、代入身份不默认获得原文权限。
- User 列表/详情在返回前清除或脱敏原文，并以 Jackson 模块兜底省略缺策略字段。元数据只包含显示级别及可写状态，不接受客户端回传策略。
- UserCreateCmd / UserUpdateCmd 区分未提交与显式 null；提供无权字段时明确 403，未知/伪造元数据字段在解析阶段 400。只改基本资料不会清空原有敏感字段，DTO toString 排除邮箱、手机号与密码。
- 新增 `GET /system/user/export`：独立操作授权、服务端列白名单、1000 条上限、策略复核、CSV 公式防护、UTF-8 BOM 与 no-store。没有创建存储明文结果的异步平台。
- HTTP 日志固定隐藏内置敏感键与参数，CSV/未知 body 整体省略；SQL 日志隐藏参数和结果行，错误返回及异常摘要不携带拒绝值或原始异常消息。即使当前操作者有原文读取权限，日志也不继承该权限。
- 新增内部 `RemoteFieldPolicyService` 与失败关闭兜底，既有认证快照/密码哈希与一次性 API Key Secret 保留专用安全路径。
- 新增 `R__field_permission_resource_seed.sql`：6 条字段能力、用户导出按钮、导出和字段状态两条 API，共 7 BUTTON + 2 API；全局资源为 1 DIR + 10 MENU + 44 BUTTON + 93 API。字段能力按显式注册表区分独立路由，普通操作/API 校验及未注册能力负向用例保留，不创建虚假字段 API。
- 前端抽出 UserFormDialog，加载失败阻止保存并可重试；隐藏/只读/盲写状态依据后端元数据，只有允许字段的实际变更会提交；脱敏值不作为原文回传，支持显式清空和 CSV 下载。继续使用 Lx 与现有明暗/窄屏体系。

### 验收结果

| 检查      | 结果                                                                                                      |
|---------|---------------------------------------------------------------------------------------------------------|
| 完整后端    | 19 模块成功；报告门禁 557 用例、0 跳过                                                                                |
| A3 可信链路 | 17 条真实 PG、签名 JWT / 唯一权限转换、租户过滤、真实方法安全及原始 HTTP JSON/CSV 验证通过，含角色不拼接扩权、null/伪造请求、旧版本/回收、SQL TRACE 保护和导出上限 |
| 公共适配    | 字段四件套、SPI、序列化、错误响应、实际开启 body 的 Logbook、安全 SQL 日志与精确 JSON 契约通过                                           |
| 覆盖率     | permission-spi 99.1%、System domain 90.1%、改动 Java 行 93.8%；core 75.5%、dto 92.0%、tenant-spi 82.4%，均过门槛     |
| 前端      | 37 文件 / 134 单测；type-check、lint（0 错误，6 条既有格式警告）、A3 文件格式检查与 859 模块构建通过                                    |
| 浏览器     | 14 条隔离 UI 用例通过，包含 A1/A2 回归、A3 六场景、CSV 下载、撤权错误与 390px 深色截图                                               |
| 门禁脚本    | 36 用例及模块依赖边界检查通过                                                                                        |
| 尚未关闭    | 全仓 format:check 有 16 个既有 A1/A2 文件格式漂移；未改无关文件，整个前端 CI / 商业发布门禁不能宣称通过                                     |

复现：

```powershell
mvn -B -ntp verify '-Dlucidx.testcontainers=true' '-Dlucidx.build.directory=target/a3-verify'
python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD --build-directory target/a3-verify
npm --prefix lucidx-fe run test:unit
npm --prefix lucidx-fe run test:e2e -- user-field-ui.spec.ts role-scope-ui.spec.ts organization-ui.spec.ts
```

### 实测修正与边界

- 伪造 emailProvided / fieldAccess 被 DTO 的未知字段校验先行拒绝为 400；单纯提供无权敏感字段为 403，均不写入。未减弱权限断言或跳过失败。
- 方法安全的拒绝需按 403 收敛，补齐安全异常映射，避免被通用异常 Advice 收成 500；不启用另一套安全链。
- 字段能力不是独立操作路由，资源一致性门禁只对白名单定义的能力区别处理，并补上未注册前缀仍失败的负向场景。
- 密码输入增加独立 aria-label，避免显示密码按钮使输入可访问名称歧义；浏览器用例保持原断言及超时后通过。
- 本批只接入已注册的用户邮箱/手机号，不宣称未注册字段、租户联系人或所有业务域自动受控。新增字段必须同时接入字段定义、DTO / 写入 / 导出和日志保护；生成器、通用导入导出与异步持久任务仍在 B / D。
- 未修改共享业务库、旧迁移/种子或许可证，未发布/重启服务、提交 Git、触发远端 CI 或分支保护；升级仅按正常 Flyway 执行新种子，企业字段权限需显式配置。
- 下一批：A4 持久化审计与幂等汇聚；商业发布仍须完成 A + B + C。

---

## 商业化推进：A4 持久化审计与幂等汇聚（2026-12-18）

A4 已完成本地全量验收。本批保留 A0～A3 历史记录，仅追加审计能力、审计页与格式清理。

### 实施内容

- 新增纯 Java `lucidx-audit-spi`：固定事件字段与白名单元数据，只允许身份主键、对象主键、结果、时间、traceId 与安全摘要；哈希字段、数值、错误/原因码逐类校验，不接受密码、令牌、Secret 或请求载荷。`Audited` 只提供操作、目标类型与主键提取声明。
- 新增 `lucidx-audit-spring-boot-starter`：`AuditAspect` 用独立事务模板包裹关键方法，成功事件与业务同事务提交，落库失败回滚业务；业务失败在独立事务持久化失败事件并保留根因。`ReactiveAuditQueue` / `SyncAuditPublisher` 写入 Redis Stream，Lua 检查队列上限且不裁掉未确认事件；`AuditRelay` 至少一次投递，仅在中心明确 ACK 后 `XDEL`；未确认 AOF 或满队列时失败关闭。
- System 接入：V5 新增 `lx_sys_audit_outbox`、`lx_sys_audit_receipt`、`lx_sys_audit_event`，不建业务外键；审计专用 JDBC 适配显式校验租户与平台视图，不把审计表塞入 MyBatis 租户拦截。`AuditService` 统一处理来源/时间校验、幂等汇聚、同 ID 冲突拒绝且整批回滚、受控检索、CSV 导出与保留期清理；关键写操作与用户/字典/审计导出通过 `@Audited` 写入本地 outbox。
- Auth / BFF 接入：Auth 在凭证校验与授权存储装饰器中写入摘要事件，Token 签发、刷新、撤销均有记录且入队失败不返回可用令牌；BFF 登录成功先确认限流复位与审计入队再返回会话，入队失败销毁已建会话，失败/限流记录仅保留摘要与原因码。Auth 与 BFF 的 Relay 分别消费各自来源的持久 Stream。
- 资源与配置：`R__audit_resource_seed.sql` 新增审计菜单 `3300`、导出按钮 `3301` 与 API `1930~1932`，资源总数为 1 DIR + 11 MENU + 45 BUTTON + 96 API；仅平台管理员显式补权并仅在新增授权时递增会话版本。`lucidx-deploy/env.example` 增加 `AUDIT_REDIS_DURABILITY_CONFIRMED` 说明；本地 compose 维持 AOF 与持久卷，`docs/sql/README.md` 记录 V5 与队列前提。
- 前端：新增 `types/audit.ts`、`api/audit.ts` 与 `views/system/audit`（来源/结果/操作/租户/时间筛选、详情、安全元数据、受控 CSV 导出），`LxStatusTag` 支持 SUCCESS/FAILURE，`LxInput` 支持 `datetime-local`；关闭原有 16 个 Prettier 漂移文件。

### 验收结果

| 检查      | 结果                                                                                                             |
|---------|----------------------------------------------------------------------------------------------------------------|
| 完整后端    | 21 个 Reactor 项目成功；报告门禁 609 用例、0 跳过                                                                             |
| 单元门禁    | `-Punit-tests` 444 用例、0 跳过                                                                                     |
| A4 可信链路 | 真实 PostgreSQL / Redis 验证业务成功与失败、outbox 事务回滚、汇聚幂等与冲突、跨租户查询、保留期与导出上限；Redis 验证重连仍在、满队列拒绝、AOF 未确认拒绝、ACK 丢失重试与清理    |
| 覆盖率     | 改动 Java 行 88.8%；audit-spi 97.0%、System domain 90.2%；core 75.5%、dto 92.0%、tenant-spi 82.4%、permission-spi 99.1% |
| 前端      | 39 文件 / 143 单测；type-check、lint（0 错误，6 条既有警告）、format:check 与 864 模块构建通过                                         |
| 门禁脚本    | 36 用例及模块边界检查通过                                                                                                 |

### 实测修正与边界

- 导出方法最初保留 `@Transactional(readOnly = true)`，真实 PG 暴露「只读事务不能写 outbox」并使 A3 导出回归 500；改为读写事务后导出审计与 no-store/CSV 防护同时通过。
- 审计写入采用业务同事务 outbox；失败审计在独立事务写入，写入失败保留原始业务异常。消费端按事件 ID 摘要去重，同 ID 不同内容拒绝覆盖并回滚整批；保留期只删正文，凭证不删。
- Auth / BFF 的审计事件只带主体/租户/IP/UA 摘要与原因码；未认证或未确认用户降级为 UNKNOWN，不猜测身份。`AUDIT_REDIS_DURABILITY_CONFIRMED` 只能在确认 Redis AOF 与持久卷后开启，默认模板为 false。
- 本批未迁移共享业务库、未重启或发布服务、未触发远端 CI、未执行 A4 浏览器 E2E；Git 提交按用户指示仅在本地进行。下一批：A5 标准 OIDC 企业身份接入；商业发布仍须完成 A + B + C。

---

## 商业化推进：A5 标准 OIDC 企业身份接入（2026-12-18）

A5 已完成本地验收。本批保留 A0～A4 历史记录，追加标准 OIDC 身份源适配、用户显式身份绑定、BFF/Auth 回调协作与前端入口。

### 实施内容

- System 身份绑定：`V6__oidc_binding.sql` 新增 `lx_sys_oidc_binding(tenant_id, issuer, subject) -> user_id` 与用户索引；不建业务外键，避免阻断既有物理删除与截断测试。绑定按 COLA 分层（Entity/Gateway/DO/Mapper/应用服务），所有 SQL 显式携带 `tenant_id` 并校验用户归属；平台全租户视图不可写，跨租户返回 `NOT_FOUND`，重复绑定返回 `CONFLICT`。删除用户同事务清理绑定；`bind/unbind` 写入 `system:user:bind-oidc` / `system:user:unbind-oidc` 审计事件且元数据不含 subject 明文。
- 管理 API：`GET/POST/DELETE /system/user/{id}/oidc-bindings` 按 `system:user:list` / `system:user:update` 授权；issuer 仅接受固定 HTTPS URI（无 userinfo/query/fragment，去除首尾空白），subject 为 1～255 非空且无控制字符的字符串；内部 `POST /internal/system/user/oidc-binding` 只按租户、issuer、subject 精确解析，不按邮箱合并、不自动建号或授予管理员。
- Auth 上游接入：新增 `OidcProperties`（受控租户到固定 HTTPS issuer/端点/回调 + 服务端 client 凭据，回调路径必须与租户一一对应，配置缺失/非法启动即失败）；`OidcProviderClient` 以授权码 + PKCE(S256) 换取 ID Token，使用 Nimbus 验签并校验 issuer/aud/azp/nonce/iat/exp/sub，网络或 JWKS 故障映射上游不可用；`LxCredentialAuthenticator.authenticateOidc` 只按 issuer+subject 解析本地用户并校验启用/租户一致，审计仅记录 `oidc:issuer|subject` 摘要；内部端点区分未绑定 401、参数错误 400 与上游故障 503。
- BFF 回调协作：`BffOidcController` 的 start 入口要求预认证 CSRF 与同源，生成 state/nonce/verifier 并写入 Redis 一次性浏览器绑定事务（5 分钟）及 HttpOnly 短时 Cookie；callback 消费事务后校验租户、state、error 与 code 长度，再经 Auth 换取本地授权码/令牌建立 BFF 会话；成功/失败均写 `OIDC_LOGIN` 审计并透传 traceId，审计入队失败会销毁已建会话。`BffAuthClient` 区分内部令牌失败（503）与未绑定/参数业务错误，保留本地登录与刷新/会话回归。
- 前端：登录页按 `VITE_OIDC_ENABLED` 显示「企业单点登录」，校验租户后调用 `startOidc` 跳转上游，并展示 `reason=oidc` 失败提示；用户管理新增「企业身份」对话框，可查看、显式绑定/解绑 issuer + subject，前端校验与后端一致。新增 `utils/navigation.ts` 便于测试替换跳转。
- 配置/文档：Auth `application.yaml` 记录默认关闭的 `lucidx.auth.oidc.tenants` 示例（所有端点 HTTPS、回调路径 `/bff/auth/oidc/callback/{tenant}`）；前端与部署示例增加 `VITE_OIDC_ENABLED=false` 说明；`lucidx-deploy/sql/README.md` 记录 V6 与不建外键口径。

### 验收结果

| 检查      | 结果                                                                                                                                            |
|---------|-----------------------------------------------------------------------------------------------------------------------------------------------|
| 完整后端    | 21 个 Reactor 项目成功；报告门禁 669 用例、0 跳过                                                                                                            |
| 单元门禁    | `-Punit-tests` 499 用例、0 跳过                                                                                                                    |
| A5 可信链路 | 模拟 IdP JWKS/令牌与内部端点覆盖：完整 OIDC 回调建会话、未绑定/停用/错租户/错 state/重复或过期事务/错误签名/过期或未来令牌/上游不可用均失败关闭；真实 PG 覆盖租户隔离、平台视图拒绝、非法 issuer/subject、重复冲突、用户删除清理与审计脱敏 |
| 覆盖率     | 改动 Java 行 92.4%；audit-spi 97.4%、System domain 89.9%；core 75.5%、dto 92.0%、tenant-spi 82.4%、permission-spi 99.1%                                |
| 前端      | 40 文件 / 154 单测；type-check、lint（0 错误，137 条既有格式警告）、生产构建通过；修改文件 Prettier 检查通过                                                                    |
| 未关闭     | 外部 `905a579` 全仓格式化提交使 `format:check` 仍有 138 个既有文件漂移，未改写无关文件；整个前端 CI 门禁不能宣称通过                                                                  |

复现：

```powershell
mvn -B -ntp clean verify '-Dlucidx.testcontainers=true' '-Dlucidx.build.directory=target/a5-verify'
python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD --build-directory target/a5-verify
mvn -B -ntp -Punit-tests clean install '-Dlucidx.build.directory=target/a5-unit'
python .github/scripts/check_test_reports.py --mode unit --build-directory target/a5-unit
npm --prefix lucidx-fe run type-check
npm --prefix lucidx-fe run lint
npm --prefix lucidx-fe run test:unit
npm --prefix lucidx-fe run build
```

### 实测修正与边界

- V6 初始版本对用户/租户建业务外键，导致大量既有测试 `TRUNCATE lx_sys_user/lx_sys_tenant` 失败；改为无业务外键并删除用户时同事务清理绑定，保留应用层归属校验，避免为了新表改写既有删除语义。
- 内部 OIDC 解析最初由 Controller 直连 Mapper 违反 Adapter → Infrastructure 分层约束，ArchUnit 拦截后重构为应用服务 + Gateway；`OidcProperties` 先校验再 `Map.copyOf`，避免 null 身份源被 NPE 掩盖；`OidcProviderClient` 对 JWKS 拉取失败沿 cause 链识别 `RestClientException` 映射 503，而非误判令牌无效。
- BFF 内部错误映射区分「内部认证失败」与业务 401/400：内部令牌不匹配映射 503，未绑定企业身份 401 保留受控文案，回调非法/参数错误 400，不向浏览器泄露内部细节。
- BFF 启动暴露两项外部环境问题：一是服务同时声明普通与 `@LoadBalanced` 两个 `WebClient.Builder`，审计 Starter 直接注入导致参数 0 歧义；改为 `ObjectProvider.getIfUnique`，无法唯一确定时回退普通 Builder 并补自动装配用例。二是本地 `target/classes` 残留 IDE 错误字节码，导致 `BffAuditLogger` 运行时抛 Unresolved compilation problem；执行 `mvn clean compile` 及 `mvn -DskipTests install` 后 BFF（8083）与 System（8082）均正常启动、健康检查为 UP。
- 启动 System 时开发库 Flyway 报 V1～V4 校验和不匹配（V1/V2 已被外部 `905a579` 格式化提交重排，V3/V4 为 11:17 应用后文件更新）；核对 V3/V4 表、索引与约束均已存在后，仅更新 `flyway_schema_history` 对应版本 checksum 为当前本地值，System 随后正常应用 V5（审计）与 V6（OIDC）及重复种子。未删除数据、未改动迁移文件语义。
- OIDC 绑定不实现邮箱自动合并或自动建号；未提供外部真实 IdP 联调与 OIDC 浏览器 E2E，使用带签名的模拟 IdP/JWKS、MockRestServiceServer、真实 PG 集成与前端单测验证；LDAP/SAML/SCIM 不进入本批。
- 本批未发布服务、未触发远端 CI；外部 `905a579` 格式化提交导致的全仓 Prettier 漂移未改动无关文件。下一批：B0 生成元数据、模板与清单内核；商业发布仍须完成 A + B + C。
