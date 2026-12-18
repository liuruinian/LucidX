# LucidX 技术栈基线（SaaS 多租户微服务平台基础框架）

| 项    | 内容                                    |
|------|---------------------------------------|
| 项目名  | LucidX                                |
| 仓库   | https://github.com/liuruinian/LucidX  |
| 文档版本 | v0.1（技术栈基线，待评审）                       |
| 日期   | 2026-12-14                            |
| 来源基线 | `scoc-service` v1.0.0（CMP-SCOC）实际依赖清单 |
| 文档性质 | 选型基线 + 版本锁定依据 + 缺口清单，**尚未进入实现**       |

> 说明：本文中标注「已验证」的版本号全部来自 `scoc-service` 的 `pom.xml`、子模块 POM 与 `cmp-scoc-fe-ultimate/package.json`，可直接核对；标注「建议」的是 LucidX 需要新增、但当前仓库没有的能力，版本在落地时按 Spring Boot 3.5 BOM 校订后锁定。

---

## 0. 定位与取舍

LucidX 不是一个新发明的框架，而是把 CMP-SCOC 已经在生产里跑通、且踩过坑的**多租户 + RBAC + 微服务治理**这套骨架抽出来，去掉行业业务（syslog 采集、定向卡、APN、Agent 平台），补齐"快速开发"最缺的三件事：**代码生成、租户自助、权限统一口径**。

三条原则：

1. **版本只在一处锁**。所有版本集中在 `lucidx-dependencies`（BOM），子模块不写版本号。
2. **starter 只做能力，不做业务**。任何 starter 里都不允许出现 `tenant`/`user` 之外的业务实体。
3. **默认行级隔离，可升级物理隔离**。不为少数大客户牺牲 90% 租户的开发效率。

---

## 1. 参考对象与差异定位

| 参考框架                   | 值得借的               | LucidX 不照抄的原因                 |
|------------------------|--------------------|-------------------------------|
| JeecgBoot / JimuReport | 代码生成器体验、Online 表单  | 单体式、前后端强耦合、租户模型较浅             |
| RuoYi-Cloud-Plus       | 模块划分清晰、starter 化彻底 | 权限模型仍是"用户-角色-菜单"三层，缺产品包/订阅业态  |
| Pig4Cloud / Lamp-Cloud | OAuth2 体系规范        | 无行级租户拦截器，隔离靠手写 `tenant_id` 条件 |
| SpringBlade            | 多租户插件思路            | 与 MyBatis-Plus 版本绑定过深         |
| COLA 5.0               | DDD 四层骨架、CQRS 分包   | 只是架构规范，不含平台能力                 |

**LucidX 的差异点**：把 CMP-SCOC 那套「全局菜单字典 → 版本化产品包 → 企业订阅快照 → 企业权限池 → 角色授权 → 用户角色 → JWT/动态导航」的 SaaS 授权链路原样保留，这是多数开源脚手架没有的部分。

---

## 2. 技术栈总览

```mermaid
flowchart TB
    subgraph FE["lucidx-fe · Vue 3.5 + Vite 8"]
        A1[Reka UI + Lx* 组件]
        A2[Pinia + vue-router]
    end
    subgraph GW["网关层"]
        B1[lucidx-gateway · SCG reactive]
        B2[北向 JWT / 南向 AK-SK / 可信身份 HMAC]
    end
    subgraph SVC["服务层"]
        C1[lucidx-auth · SAS 1.5.8]
        C2[lucidx-system · 租户/RBAC/字典/审计]
        C3[lucidx-module-* · 生成器产出的业务域]
    end
    subgraph INFRA["基础设施"]
        D1[(PostgreSQL 16)]
        D2[(Redis Cluster)]
        D3[(Doris / OLAP 可选)]
        D4[MinIO]
        D5[Kafka]
        D6[Nacos 3.2.4]
    end
    FE --> GW --> SVC --> INFRA
```

| 层    | 关键技术                                | 版本                       |
|------|-------------------------------------|--------------------------|
| 运行环境 | JDK                                 | 17（已验证）；建议升至 21 LTS 待定   |
| 应用框架 | Spring Boot                         | 3.5.16                   |
| 微服务  | Spring Cloud / Spring Cloud Alibaba | 2025.0.0 / 2025.0.0.0    |
| 注册配置 | Nacos Server + Client               | 3.2.4 / 3.2.4            |
| 持久层  | MyBatis-Plus + PostgreSQL           | 3.5.16 / 42.7.12         |
| 缓存   | Redis Cluster + Redisson + Caffeine | 3.52.0                   |
| 认证   | Spring Authorization Server         | 1.5.8                    |
| 网关   | Spring Cloud Gateway (WebFlux)      | 随 SC 2025.0.0            |
| 容错   | Resilience4j                        | 2.2.0                    |
| 文档   | Knife4j + springdoc                 | 4.5.0 / 2.8.6            |
| 前端   | Vue + Vite + TypeScript             | 3.5.32 / 8.0.8 / 6.0     |
| 编排调度 | Flowable / LiteFlow / XXL-Job       | 7.1.0 / 2.15.3.2 / 3.3.0 |

---

## 3. 语言与构建底座

| 项       | 选型                                                             | 状态                                         |
|---------|----------------------------------------------------------------|--------------------------------------------|
| JDK     | 17                                                             | 已验证（`java.version=17`）                     |
| JDK（建议） | 21 LTS                                                         | 建议：新框架无历史包袱，可吃虚拟线程 + JEP 400 默认 UTF-8      |
| 构建      | Maven 多模块 reactor                                              | 已验证                                        |
| 代码生成    | Lombok 1.18.36 + MapStruct 1.6.3                               | 已验证（`annotationProcessorPaths` 同时注册，顺序不能反） |
| 编译参数    | `-parameters true`、UTF-8、`useIncrementalCompilation=false`（建议） | 已验证 + 建议                                   |
| 私仓      | 内部 Maven release 仓                                             | 已验证                                        |
| 镜像      | fabric8 docker-maven-plugin 0.45.1                             | 已验证                                        |
| 多架构     | `Dockerfile` / `Dockerfile-ARM64` 双文件                          | 已验证                                        |

### 3.1 LucidX Maven 结构（建议）

```text
LucidX/
├── lucidx-parent/          # 父 POM：编码、插件、仓库、镜像
├── lucidx-dependencies/    # BOM：唯一版本锁定点
├── lucidx-common/
│   ├── lucidx-core/            # R / ServiceException / 上下文 / 工具
│   ├── lucidx-dto/             # COLA dto、分页、通用 VO
│   └── lucidx-tenant-spi/      # 租户上下文与忽略注解（跨 starter 复用）
├── lucidx-starters/        # 见 §8
├── lucidx-services/
│   ├── lucidx-gateway/
│   ├── lucidx-auth/
│   ├── lucidx-system/
│   └── lucidx-module-demo/     # 脚手架示例业务域
├── lucidx-codegen/         # 代码生成器（CLI + Web）
├── lucidx-archetype/       # 新业务域脚手架
├── lucidx-test-support/    # Testcontainers 基类、ArchUnit 规则
├── lucidx-fe/              # 前端
└── lucidx-deploy/          # docker / nacos / sql / docs
```

---

## 4. Java / Spring 版本矩阵（**禁止随意升级**）

| 依赖                          | 版本            | 为什么锁这个版本                                                                                                                                                    |
|-----------------------------|---------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Spring Boot                 | 3.5.16        | 全局基线，其余版本均以其 BOM 为锚                                                                                                                                         |
| Spring Cloud                | 2025.0.0      | 与 Boot 3.5 配套的唯一合法线                                                                                                                                         |
| Spring Cloud Alibaba        | 2025.0.0.0    | 同上                                                                                                                                                          |
| Nacos Client                | **3.2.4**     | SCA BOM 传递 3.0.3，其长连接 token 过期后无法自愈 → 配置读取持续 403，已在生产触发事故。必须覆盖到与服务端同代                                                                                       |
| springdoc-openapi           | **2.8.6**     | Knife4j 4.5.0 传递 2.3.0，与 Spring Framework 6.2 不兼容（`ControllerAdviceBean(Object)` NoSuchMethodError）                                                         |
| Knife4j                     | 4.5.0（+ 兼容补丁） | 必须提供 `Knife4jCompatibleOpenApiCustomizer` 覆写 `customise()`，否则 springdoc 2.7+ 的 `groupConfigs` 由 `List` 改 `Set` 会在 `addOrderExtension()` 抛 NoSuchMethodError |
| Spring Authorization Server | 1.5.8         | Spring Security 6.5 配套                                                                                                                                      |
| Resilience4j                | 2.2.0         | 已替代 Sentinel；网关用 `reactor` 模块，服务用 `spring-boot3` + `spring-cloud2`                                                                                          |

### 4.1 已知升级陷阱登记表

| 陷阱                       | 现象                                                              | 处置                                                                             |
|--------------------------|-----------------------------------------------------------------|--------------------------------------------------------------------------------|
| Nacos Client 跟 SCA BOM 走 | 配置中心 403 `token expired`，无法自愈                                   | 根 BOM 强制覆盖 3.2.4                                                               |
| AgentScope 官方 BOM        | 带入 Spring Boot 4 / Spring 7，污染基线                                | 只引 `core`/`harness`/`extensions-model-openai` 三个坐标，不 import 其 BOM              |
| Java 17 + Windows 中文环境   | `file.encoding` 默认 GBK，Nacos YAML 解析抛 `MalformedInputException` | `spring-boot-maven-plugin` 注入 `-Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8` |
| Maven 增量编译               | 偶发坏字节码导致 Mockito `ClassNotFoundException: List`                 | `-Dmaven.compiler.useIncrementalCompilation=false`                             |

---

## 5. 数据层技术栈

| 能力        | 选型                                   | 版本                 |
|-----------|--------------------------------------|--------------------|
| 主库        | PostgreSQL                           | 42.7.12（Server 16） |
| ORM       | MyBatis-Plus（`spring-boot3-starter`） | 3.5.16             |
| 分页 SQL 解析 | `mybatis-plus-jsqlparser`            | 3.5.16             |
| 多数据源      | dynamic-datasource                   | 4.5.0              |
| 连接池       | Druid                                | 1.2.27             |
| OLAP（可选）  | Doris（MySQL 协议，`mysql-connector-j`）  | 已验证                |
| 本地缓存      | Caffeine                             | 随 Boot BOM         |
| 分布式缓存/锁   | Redis Cluster（Lettuce 池化）+ Redisson  | 3.52.0             |
| 数据库版本管理   | **Flyway**（建议，替代裸 SQL 脚本）            | Boot BOM 托管        |
| 分库分表（可选）  | ShardingSphere-JDBC                  | 建议，暂不引入            |

**关键约定**

- 主键策略、审计字段（`created_by/created_at/updated_by/updated_at`）由 `LxMetaObjectHandler` 统一填充，业务不手写；删除统一为物理删除，不再使用逻辑删除字段。
- 跨租户显式查询必须标 `@InterceptorIgnore(tenantLine = "true")`，否则平台上下文会被拦截器追加当前租户条件而返回空集。
- 唯一索引必须显式带 `tenant_id`（`uk_xxx(tenant_id, code)`），这是行级隔离下最容易漏的一条。
- 需要 `ON CONFLICT` 的写法**不带列目标**（`ON CONFLICT DO NOTHING`），避免不同环境主键构成不一致导致迁移失败。

---

## 6. 多租户技术栈

### 6.1 三种隔离模型对比

| 模型                | 隔离度 | 成本                       | 适用          |
|-------------------|-----|--------------------------|-------------|
| 行级 `tenant_id`    | 低   | 最低，一次建表服务所有租户            | 90% 中小客户    |
| Schema-per-tenant | 中   | 中，DDL 需按租户执行，连接需切 schema | 中大客户、需自定义字段 |
| DB-per-tenant     | 高   | 高，运维与备份翻倍                | 强监管、数据不可同库  |

### 6.2 LucidX 默认选型：**行级为默认 + 物理隔离可插拔**

| 组件                                   | 职责                                                                  |
|--------------------------------------|---------------------------------------------------------------------|
| `TenantContext`（ThreadLocal + 传递装饰器） | 持有 `tenantId`、是否平台跨租户、操作者                                           |
| `TenantContextFilter`                | 从 JWT 解析 `tenant_id`；超管读 `X-Tenant-ID`；校验租户状态与 `session_version`    |
| `LucidTenantLineHandler`             | MyBatis-Plus `TenantLineInnerInterceptor`，自动追加 `tenant_id`          |
| `TenantIsolationStrategy`（建议新增）      | SPI：`ROW` / `SCHEMA` / `DATASOURCE` 三种实现，按租户配置切换                    |
| `dynamic-datasource`                 | 承载 `DATASOURCE` 模式；`SCHEMA` 模式通过 `search_path` 或 `currentSchema` 切换 |
| `@TenantIgnore`                      | 代替裸注解，语义化标记"豁免表"与"显式跨租户查询"                                          |

**三种身份模式（沿用已验证设计）**

| 模式    | 判据                               | 数据范围               |
|-------|----------------------------------|--------------------|
| 平台全租户 | 平台租户 + `ROLE_ADMIN` + 未显式选企业     | 跨租户只读，写操作必须收敛到具体企业 |
| 企业自身  | 普通租户 JWT                         | 仅本租户               |
| 超管代入  | JWT `tenant_id` 为目标企业 + `act_by` | 目标企业权限池            |

> 注意：`platform` 标记必须来自租户作用域判定（平台租户 + 管理员），不能只判断"是否 ROLE_ADMIN"，否则代入企业的租户管理员会被误放开为全租户。

---

## 7. 认证授权技术栈

| 能力    | 选型                                                              | 版本    |
|-------|-----------------------------------------------------------------|-------|
| 授权服务器 | Spring Authorization Server                                     | 1.5.8 |
| 授权模式  | 授权码 + PKCE、密码、客户端凭证、刷新令牌                                        | —     |
| 令牌    | JWT（`spring-security-oauth2-jose`），RS256                        | 已验证   |
| 会话    | Redis 分布式会话 + `session_version`（`tsv`）失效                        | 已验证   |
| 资源服务  | `spring-security-oauth2-resource-server`（servlet + reactive 双栈） | 已验证   |
| 权限判定  | JWT 内嵌 `permissions/roles`，**不每请求查库**                           | 已验证   |
| 方法级鉴权 | `@PreAuthorize` + `PermissionEvaluator`                         | 已验证   |
| 网关    | JWT 验签 + Caffeine 缓存 + Redis 黑名单                                | 已验证   |
| 南向开放  | HMAC-SHA256 AK/SK 签名 + 时间戳防重放                                   | 已验证   |
| 可信身份  | Kong → HMAC 信任头 → 调 system 授权 → 注入下游                            | 已验证   |

### 7.1 权限模型（LucidX 保留的核心资产）

```mermaid
flowchart LR
    M[全局菜单字典] --> P[版本化产品包]
    P --> S[企业订阅快照]
    S --> Pool[企业权限池]
    Pool --> RM[角色授权]
    RM --> UR[用户角色]
    UR --> JWT[JWT permissions / 动态导航]
```

**两条硬约束**

1. `menu` 是**全局唯一字典，不做租户副本**；企业能用什么由权限池决定。
2. 权限池是**写时上限**，不是运行时事实源；运行时以 `role_menu` 为准。

### 7.2 建议补强

| 缺口                  | 建议方案                                                                          |
|---------------------|-------------------------------------------------------------------------------|
| 菜单/按钮权限与 API 权限两套口径 | 统一为**资源树**（`resource` 表同时承载 menu / button / api），生成器同时产出两端                    |
| 缺数据权限（行级数据范围）       | `lucidx-data-scope-starter`：注解 + SpEL 表达式 → 自动拼 `WHERE`                       |
| 缺统一幂等               | `lucidx-idempotent-starter`：`@Idempotent(key = "#req.orderNo")` + Redis SETNX |
| 缺租户自助开通/计费          | `lucidx-system` 增 `tenant-provisioning` 子域 + 计量埋点（计费引擎暂留接口）                   |

---

## 8. 集成 Starter 清单

| Starter                                                  | 能力                                                          | 来源状态          |
|----------------------------------------------------------|-------------------------------------------------------------|---------------|
| `lucidx-core`                                            | `R<T>`、`ServiceException`、`GlobalExceptionHandler`、租户上下文、工具 | 抽取已验证         |
| `lucidx-orm-starter`                                     | MP + 多租户 + 数据权限 + 审计字段 + 分页                                 | 抽取已验证         |
| `lucidx-resource-server-starter`                         | JWT 资源服务器 + 权限表达式                                           | 抽取已验证         |
| `lucidx-web-starter`（建议新增）                               | 统一响应、参数校验、请求日志（Logbook）、跨域、XSS                              | 建议新增          |
| `lucidx-redis-starter` / `lucidx-redis-reactive-starter` | 序列化、Key 前缀、分布式锁、限流                                          | 抽取已验证         |
| `lucidx-logging-starter`                                 | Logback + Logstash encoder + TraceId                        | 抽取已验证         |
| `lucidx-gateway-starter`                                 | 动态路由（Nacos）、精准限流、流量染色、灰度                                    | 抽取已验证         |
| `lucidx-openapi-starter`                                 | 南向 AK/SK 验签、防重放、AppKey 管理                                   | 抽取已验证         |
| `lucidx-audit-starter`                                   | 操作审计（`@AuditLog`）、登录日志、变更留痕                                 | 抽取已验证         |
| `lucidx-minio-starter`                                   | 对象存储、预签名 URL、桶策略                                            | 抽取已验证         |
| `lucidx-kafka-starter`                                   | 生产/消费模板、死信队列、幂等消费                                           | 抽取已验证         |
| `lucidx-job-starter`                                     | XXL-Job 执行器封装                                               | 抽取已验证         |
| `lucidx-flowable-starter`                                | 流程定义/实例/任务、动态表单、节点字段权限                                      | 抽取已验证         |
| `lucidx-rule-starter`                                    | LiteFlow + Nacos 规则热更新                                      | 抽取已验证（业务规则剥离） |
| `lucidx-export-starter`                                  | 分层导出 SPI + 分页流式写                                            | 抽取已验证         |
| `lucidx-sms-starter`                                     | 短信通道抽象（多供应商）                                                | 抽取已验证         |
| `lucidx-idempotent-starter`                              | 幂等键、防重复提交                                                   | **建议新增**      |
| `lucidx-datascope-starter`                               | 数据范围表达式                                                     | **建议新增**      |
| `lucidx-tenant-onboarding-starter`                       | 租户开通编排（建库/建 schema/初始化管理员）                                  | **建议新增**      |

---

## 9. 业务通用能力组件

| 领域       | 选型                               | 版本         | 说明                           |
|----------|----------------------------------|------------|------------------------------|
| 工作流      | Flowable                         | 7.1.0      | 含 `process` + `rest` starter |
| 规则编排     | LiteFlow + `liteflow-rule-nacos` | 2.15.3.2   | 规则链 Nacos 热更新                |
| 任务调度     | XXL-Job                          | 3.3.0      | admin console + 执行器          |
| 消息       | Kafka                            | 随 Boot BOM | 含 DLQ 持久化                    |
| 对象存储     | MinIO                            | 8.6.0      |                              |
| Excel    | EasyExcel                        | 4.0.3      | 流式读写                         |
| 规则引擎（可选） | Drools / Aviator                 | 建议         | 表达式场景用 Aviator 更轻            |
| 搜索（可选）   | OpenSearch / Elasticsearch       | 建议         | 日志检索量大时引入                    |
| 图形校验     | Pcap4J                           | 1.7.5      | 仅抓包类需求，optional              |

---

## 10. 可观测性技术栈

| 能力       | 选型                                                     | 状态             |
|----------|--------------------------------------------------------|----------------|
| 日志       | Logback 1.5.36 + Logstash encoder + SkyWalking TraceId | 已验证            |
| HTTP 出入参 | Zalando Logbook                                        | 3.12.3         |
| 指标       | Actuator + Micrometer（建议加 Prometheus registry）         | 部分             |
| 链路       | SkyWalking Java Agent                                  | 9.5.0（基础镜像内预装） |
| 诊断       | Arthas                                                 | 基础镜像内预装        |
| 健康检查     | Actuator readiness/liveness + K8s probe                | 建议补齐           |
| 前端监控     | Sentry（建议）                                             | 待定             |

---

## 11. 前端技术栈（`lucidx-fe`）

| 层      | 选型                                                                    | 版本                   |
|--------|-----------------------------------------------------------------------|----------------------|
| 框架     | Vue                                                                   | 3.5.32               |
| 构建     | Vite                                                                  | 8.0.8                |
| 语言     | TypeScript                                                            | 6.0（`vue-tsc` 3.2.6） |
| 路由/状态  | vue-router 5.0.4 / Pinia 3.0.4 + persistedstate 4.7.1                 | 已验证                  |
| 无头组件   | Reka UI                                                               | 2.10.5               |
| 自研组件   | `Lx*` 组件体系（由 `Scoc*` 重命名）                                             | Token 体系沿用           |
| 样式     | SCSS + Design Token（`--c-*` 语义令牌，`data-theme` 明暗切换）                   | 已验证                  |
| 表格/虚拟化 | TanStack Table 8.21.3 / vue-virtual 3.13.39                           | 已验证                  |
| 图表     | ECharts                                                               | 6.1.0                |
| 图编排    | @xyflow/vue 2.0.3 / three 0.186                                       | 已验证                  |
| BPMN   | bpmn-js 18 + properties-panel 5.54 + camunda-moddle 7                 | 已验证                  |
| 代码编辑   | CodeMirror 6（json/sql/xml）                                            | 已验证                  |
| 富文本/文档 | wangeditor 5 / docx-preview                                           | 已验证                  |
| 工具     | axios 1.16、dompurify 3.4、marked 18、motion 13、xlsx 0.18、node-forge 1.4 | 已验证                  |
| 规范     | oxlint 1.60 + ESLint 10 + Prettier 3.8                                | 已验证                  |
| E2E    | Playwright                                                            | 1.56                 |
| 单测     | **Vitest（建议新增）**                                                      | 当前缺失                 |
| 国际化    | **vue-i18n（建议新增）**                                                    | 当前缺失                 |
| 运行时    | Node ^20.19 或 >=22.12                                                 | 已验证                  |

**前端建议补强**

1. **Design Token 单一源**：新代码只用 `--c-*` 语义令牌，禁止页面私有颜色。
2. **业务域模板**：`lucidx-fe/src/views/_template/` 由代码生成器填充，含列表/表单/详情/权限四件套。
3. **Schema 驱动表单**：可选 `form-create` 或自研 schema 渲染器，复用后端字典与校验规则。
4. **路由审计脚本**：沿用 `audit:routes / contrast / states / shots` 这类自动化巡检。

---

## 12. 构建、交付与运维

| 项     | 选型                                                      | 状态          |
|-------|---------------------------------------------------------|-------------|
| 镜像构建  | fabric8 docker-maven-plugin 0.45.1                      | 已验证         |
| 基础镜像  | JDK17 + PG client + SkyWalking Agent 9.5.0 + Arthas，多架构 | 已验证         |
| 编排    | Docker Compose（本地）/ K8s + Helm（建议生产）                    | 部分          |
| 配置中心  | Nacos 3.2.4，`spring.config.import` 三层                   | 已验证         |
| CI/CD | **Jenkins / GitHub Actions（建议新增）**                      | 当前仓库无 CI 配置 |
| 密钥管理  | 环境变量注入（不在配置仓留明文）                                        | 已验证         |

### 12.1 Nacos 配置分层（沿用）

```text
application-common.yaml            # Actuator / Jackson / Feign / Resilience4j 公共默认
   ↓
shared-{db,redis,minio,kafka,log,sso,ai}.yaml
   ↓
lucidx-{gateway,auth,system}.yaml  # 服务级覆盖
```

---

## 13. 测试技术栈

| 层     | 选型                                                               | 状态   |
|-------|------------------------------------------------------------------|------|
| 单元测试  | JUnit 5 + Mockito + AssertJ（`spring-boot-starter-test`）          | 已验证  |
| 集成测试  | Testcontainers（PostgreSQL）                                       | 已验证  |
| 架构守护  | **ArchUnit（建议）**：强制 `adapter → app → domain ← infrastructure` 单向 | 建议新增 |
| 覆盖率   | **JaCoCo（建议）** + 门禁                                              | 建议新增 |
| 契约测试  | Spring Cloud Contract（建议，Feign 契约层适用）                            | 建议新增 |
| E2E   | Playwright                                                       | 1.56 |
| 一致性测试 | Entity 与 DataObject 字段类型必须完全一致（沿用已验证做法）                          | 已验证  |

---

## 14. 安全基线（CVE 覆盖清单，沿用已验证做法）

| 依赖                                                | 覆盖版本                             | 原因                               |
|---------------------------------------------------|----------------------------------|----------------------------------|
| Netty                                             | 4.1.137.Final                    | 多个 2026 系列 CVE                   |
| Bouncy Castle                                     | 1.85                             | MinIO / AuthServer 传递依赖          |
| Tomcat embed                                      | 10.1.56                          | CVE-2026-53434/55276/55956/55955 |
| Jackson-databind                                  | 2.21.6                           | CVE-2026-19032/83557/77310       |
| Logback                                           | 1.5.36                           | CVE-2026-13006                   |
| httpclient5 / httpcore5                           | 5.6.4 / 5.4.3                    | CVE-2026-54399/54428             |
| commons-lang3 / beanutils / fileupload / compress | 3.18.0 / 1.11.0 / 1.6.0 / 1.27.1 | 各自 CVE                           |
| snappy-java / lz4-java                            | 1.1.10.4 / 1.8.1                 | Kafka 传递依赖                       |

**基线原则**：任何 `mvn dependency:tree` 中出现的、低于上表的传递版本，一律在 BOM 里显式覆盖并写明 CVE 编号。

---

## 15. 待确认决策（进入设计前必须定）

| #  | 决策点         | 选项                         | 建议                                         |
|----|-------------|----------------------------|--------------------------------------------|
| D1 | 租户隔离默认模型    | 行级 / Schema / DB / 混合      | **混合：默认行级 + SPI 可插拔**                      |
| D2 | JDK 基线      | 17 / 21 LTS                | **21 LTS**（新项目无包袱）                         |
| D3 | 前端形态        | 单体 SPA / 模块联邦微前端           | **单体 SPA + 业务域模板**（微前端的运维成本对内部平台不划算）       |
| D4 | 分布式事务       | 不做 / 本地消息表 / Seata         | **本地消息表 + 幂等**（Seata AT 对 PG 支持一般，运维重）     |
| D5 | 服务拆分粒度      | 4 服务 / 按域拆 8+              | **先 4 个（gateway/auth/system/demo），业务域按需拆** |
| D6 | 代码生成器形态     | Maven 插件 / CLI / Web 页面    | **CLI + Web 双入口，共享同一模板引擎**                 |
| D7 | 是否保留 AI 能力域 | 保留骨架 / 完全剥离                | 待定（AgentScope 会牵制 Spring 版本）               |
| D8 | 数据库迁移工具     | 裸 SQL / Flyway / Liquibase | **Flyway**                                 |

---

## 16. 附：与 CMP-SCOC 的资产映射

| CMP-SCOC 资产                                                | LucidX 处置                                         |
|------------------------------------------------------------|---------------------------------------------------|
| `TenantContextFilter` / `ScocTenantLineHandler`            | 直接迁移 → `lucidx-tenant-spi` + `lucidx-orm-starter` |
| 菜单/产品包/订阅/权限池/角色 表结构                                       | 直接迁移 → `lucidx-system`，去行业字段                      |
| `Scoc*Controller` 19 个                                     | 挑 IAM、RBAC、syscfg、datasource、apigateway 迁移，其余剥离   |
| rsyslog / panalog / kafka-receiver / 定向 / APN / SIM / pcap | **不迁移**                                           |
| Agent 平台 6 模块                                              | 不迁移（独立性太强，可另仓）                                    |
| `--c-*` 设计令牌 + `Scoc*` 组件                                  | 重命名为 `Lx*` 迁移                                     |
| 多租户 SaaS 运维治理（诊断/快照/回滚）                                    | 迁移（这是差异化资产）                                       |
