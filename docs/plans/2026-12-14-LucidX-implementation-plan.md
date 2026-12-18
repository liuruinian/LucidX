# LucidX v0.1 实施计划

| 项    | 内容                                                                                   |
|------|--------------------------------------------------------------------------------------|
| 项目   | LucidX                                                                               |
| 依据   | `2026-12-14-LucidX-design.md`（设计定稿）+ `2026-12-14-LucidX-tech-stack-design.md`（技术栈基线） |
| 日期   | 2026-12-14                                                                           |
| 范围   | v0.1 垂直切片：S1~S6，共 6 阶段 / 38 个任务                                                      |
| 完成定义 | 第 5.7 节 7 条验收全过 + CI 四 job 全绿                                                        |

---

## 前置：仓库初始化（T0）

| #    | 任务                                                                                 | 产出                        | 验收                             |
|------|------------------------------------------------------------------------------------|---------------------------|--------------------------------|
| T0-1 | 初始化仓库结构与 `.gitignore` / `.editorconfig` / `.gitattributes`                         | `main` 分支可 clone          | 空仓库能 clone                     |
| T0-2 | 配置分支保护：`main` 禁止直推，PR 需 4 个 CI job 全绿                                              | 仓库设置                      | 尝试直推被拒                         |
| T0-3 | 配置私仓凭据（GitHub Packages 或自有 Nexus）                                                  | `settings.xml` 示例入库（不含明文） | `mvn deploy` 能推到私仓             |
| T0-4 | `lucidx-deploy/` 下 `docker-compose.yaml`：postgres 16 + redis cluster + nacos 3.2.4 | 一条命令起本地依赖                 | `docker compose up -d` 后三个服务健康 |

**T0 完成后才能开始 S1。**

---

## S1 骨架（6 任务）

目标：跑通"Nacos 配置 + 一个最小 Spring Boot 应用"，同时把 Enforcer 规则立起来。

| #    | 任务                                                                                                                                        | 产出文件                          | 验收                                                                            |
|------|-------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------|-------------------------------------------------------------------------------|
| S1-1 | `lucidx-parent`：编码 UTF-8、`-parameters`、编译器插件（Lombok + MapStruct 注解处理器）、`maven-enforcer-plugin` 六条规则                                       | `lucidx-parent/pom.xml`       | 故意加一条违规依赖 → 构建失败并给出规则名                                                        |
| S1-2 | `lucidx-dependencies`：外部版本段 + 自有模块版本段；Nacos Client 强制 3.2.4、springdoc 强制 2.8.6                                                            | `lucidx-dependencies/pom.xml` | `mvn dependency:tree` 中无 3.0.3 / 2.3.0                                        |
| S1-3 | `lucidx-core`：`R<T>`、`ServiceException`、`ErrorCode` 枚举、`LxConstants`、`IdGenerator`                                                        | 约 8 个类                        | 单测覆盖 `R` 的成功/失败构造                                                             |
| S1-4 | `lucidx-dto`：`PageQuery`、`PageResult<T>`、`BaseVO`、`BaseCmd`                                                                               | 约 4 个类                        | 编译通过，被 core 引用                                                                |
| S1-5 | `lucidx-tenant-spi`：`LxTenant` record、`TenantContextHolder`（ThreadLocal + 传递装饰）、`@TenantIgnore`、`IsolationStrategy` 接口、`IsolationMode` 枚举 | 约 6 个类                        | 单测覆盖"设置→读取→清理"与异步传递                                                           |
| S1-6 | **组合验证**：临时建一个最小的 `lucidx-system` 空壳（只有 `@SpringBootApplication` + Nacos config import），启动一次                                              | 临时模块                          | JDK 21 + Boot 3.5.16 + Nacos 3.2.4 组合能正常启动并拉到远端配置；无 `MalformedInputException` |

> S1-6 是风险闸门。设计文档 §9 已登记该组合未在 scoc-service 验证；**若启动失败，必须在 S2 之前解决，不要把版本问题带进 starter 开发。**

---

## S2 六个 Starter（9 任务）

目标：每个 starter 独立可跑，四件套测试全绿。

| #    | 任务                        | 关键内容                                                                                                                       | 验收                                 |
|------|---------------------------|----------------------------------------------------------------------------------------------------------------------------|------------------------------------|
| S2-1 | `lucidx-test-support`     | Testcontainers PG 基类、`TenantIsolationTestSupport`、ArchUnit 规则集、`EntityDataObjectConsistencyTest`                           | 被任一模块 test scope 引用即可用             |
| S2-2 | `web` starter             | `GlobalExceptionHandler`（覆盖 `ServiceException`/校验异常/兜底）、`R` 序列化、`TraceIdFilter`、`XssFilter`、校验分组                           | 四件套 + 异常响应体格式断言                    |
| S2-3 | `orm` starter             | `MybatisPlusInterceptor`（租户→分页顺序不能反）、`LxTenantLineHandler`、`LxMetaObjectHandler`、`RowIsolationStrategy`、`ignore-tables` 配置 | 四件套 + Testcontainers 验证"A 写 B 查为空" |
| S2-4 | `resource-server` starter | `SecurityFilterChain`、`JwtAuthenticationConverter`（`permissions` → authorities）、`TenantContextFilter`（order -90）           | 四件套 + 伪造 JWT 验证 authorities 正确     |
| S2-5 | `redis` starter           | `RedisTemplate`（Jackson 序列化 + 租户 Key 前缀）、`RedissonClient`、`LxLock` 工具                                                      | 四件套 + 测试容器验证锁互斥                    |
| S2-6 | `logging` starter         | Logback 结构化输出、MDC 注入 `traceId`/`tenantCode`、Logbook 装配                                                                     | 四件套 + 断言日志行含 tenantCode            |
| S2-7 | `gateway` starter         | 动态路由定位器（Nacos）、限流 `KeyResolver`（按 tenantId）、灰度过滤器                                                                          | 四件套 + 路由从配置刷新后生效                   |
| S2-8 | ORM 启动自检                  | "含 `tenant_id` 的表 ∩ ignore-tables = ∅" 一致性用例                                                                               | 故意漏配一张表 → 用例失败                     |
| S2-9 | ArchUnit 全量接入             | 分层单向 + 跨租户查询必须标注                                                                                                           | 故意打破分层 → 构建失败                      |

**S2 完成标志**：`mvn -T 1C verify` 全绿，六个 starter 各自可被单独引入并启动。

---

## S3 认证与系统服务（10 任务）

目标：能登录、能切租户、能分配权限。

| #     | 任务                                             | 关键内容                                                                                                               | 验收                                             |
|-------|------------------------------------------------|--------------------------------------------------------------------------------------------------------------------|------------------------------------------------|
| S3-1  | `lucidx-deploy/sql/migration/V1__baseline.sql` | 七张表 + 索引 + 唯一索引（设计 2.4）                                                                                            | Flyway 在空库执行成功                                 |
| S3-2  | `lucidx-deploy/sql/seed/R__resource_seed.sql`  | 平台基础资源树：系统管理 DIR + 5 个 MENU + BUTTON + API                                                                         | 重复执行幂等（`ON CONFLICT DO NOTHING`）               |
| S3-3  | `lucidx-api-system`                            | `RemoteTenantService`（租户解析/状态）、`RemoteUserService`（用户/权限加载）、`RemotePermissionService`                              | 契约编译通过，含 `FallbackFactory`                     |
| S3-4  | `lucidx-system` 骨架                             | COLA 四层包结构、`@SpringBootApplication`、Nacos discovery/config、Flyway 启动                                               | 服务起在 8082，`/actuator/health` UP                |
| S3-5  | 租户域                                            | `TenantController` + `TenantCommandService`/`TenantQueryService` + 四层，含 `session_version` 递增                       | 建租户后 `session_version=0`；停用后 `+1`              |
| S3-6  | 用户域                                            | 用户 CRUD + 密码 BCrypt + 用户-角色绑定                                                                                      | 同租户同名用户唯一；跨租户可同名                               |
| S3-7  | 角色域                                            | 角色 CRUD + **资源分配（写时展开）** + 差集预览接口                                                                                  | 勾选 MENU → 关系表落 13 行（1 MENU + 5 BUTTON + 7 API） |
| S3-8  | 资源域                                            | 资源树 CRUD + `/system/resource/nav`（按 JWT 过滤）                                                                        | 无权限用户 nav 只返回其可见 MENU                          |
| S3-9  | `lucidx-auth`                                  | SAS 1.5.8：授权码 + PKCE、密码、客户端凭证、刷新；JWT 内嵌 `permissions`/`roles`/`tenant_id`/`tsv`；Redis `OAuth2AuthorizationService` | 登录拿到 JWT，解析出全部 claim                           |
| S3-10 | `lucidx-gateway`                               | SCG 路由（Nacos 动态）、JWT 验签 + Caffeine 缓存、Redis 黑名单、剥离伪造 `X-Lx-*` 头                                                    | 无 token 401；伪造租户头被剥离                           |

**S3 完成标志**：Postman / curl 走完「登录 → 查询 tenant 列表 → 建角色 → 分配资源 → 建用户 → 该用户登录 → nav 正确」全链路。

---

## S4 前端骨架（8 任务）

目标：端到端可见可用，E2E 前两条通过。

| #    | 任务                    | 关键内容                                                                                                        | 验收                                            |
|------|-----------------------|-------------------------------------------------------------------------------------------------------------|-----------------------------------------------|
| S4-1 | 工程初始化                 | Vite 8 + Vue 3.5 + TS 6 + ESLint/oxlint/Prettier + **eslint-plugin-boundaries** + 路径别名                      | `npm run lint` / `type-check` 通过              |
| S4-2 | 设计令牌                  | `primitive.scss`（`--p-*`）+ `semantic.scss`（`--c-*`，light/dark）+ 基础 reset                                    | 切换 `data-theme` 全站变色；无 `--scoc-*` 残留          |
| S4-3 | `ui/` 组件              | `LxButton` `LxInput` `LxInputNumber` `LxSelect` `LxDialog` `LxDrawer` `LxSwitch` `LxDatePicker` + Vitest 用例 | boundaries 规则验证：`ui/` import `api/` 时 lint 报错 |
| S4-4 | `data/` + `patterns/` | `LxDataTable`（受控）、`LxPagination`、`LxFilterBar`、`LxPageHeader`、`LxEmptyState`、`useTable`                     | `useTable` 单测覆盖分页/排序/筛选参数拼装                   |
| S4-5 | 布局与动态路由               | `BasicLayout` + 侧栏渲染 + `router.addRoute` 动态注册（catch-all 最后）+ 刷新重建                                           | 硬刷新任意页面不 404                                  |
| S4-6 | 登录与请求层                | 登录页、`auth` store、axios 拦截器、**401 单飞刷新**、`v-perm` 指令                                                         | 并发 3 个 401 只触发 1 次刷新                          |
| S4-7 | 5 个业务页                | `system/tenant` `system/user` `system/role`（含资源分配树）`system/resource` + 字典                                   | 5 页 CRUD 可用，角色页资源树可勾选保存                       |
| S4-8 | E2E 前两条               | Playwright：登录 → 侧栏按权限渲染；建租户 → 建角色 → 分配 → 建用户 → 换登录                                                          | 两条链路自动通过                                      |

**S4 完成标志**：设计 5.7 验收项 1、2、4 在真实链路下通过。

---

## S5 代码生成器（8 任务）

目标：7 条验收全过。**这是 v0.1 的核心价值验证点。**

| #    | 任务           | 关键内容                                                                              | 验收                                        |
|------|--------------|-----------------------------------------------------------------------------------|-------------------------------------------|
| S5-1 | `core` 元数据层  | 读 `information_schema`（列/类型/可空/默认值/注释/主键/索引）；读 `.lucidx/{module}.yaml` 覆盖项        | 对一个样本表产出的元数据与 `\d` 结果一致                   |
| S5-2 | `core` 类型映射  | PG → Java / TS / 控件 三段映射表（设计 5.3）                                                 | 覆盖 9 种类型的单测                               |
| S5-3 | 后端模板         | 14 个文件模板，含 A/B/C 分类标记与 Ext 扩展点接入                                                  | 渲染出的代码 `mvn compile` 通过                   |
| S5-4 | 前端模板         | 6 个文件模板（含 Vitest 用例）                                                              | 渲染出的代码 `vue-tsc` 通过                       |
| S5-5 | SQL 与资源种子模板  | Flyway 建表迁移 + 11 行资源树种子（可重复执行）                                                    | 种子执行两遍无副作用                                |
| S5-6 | 幂等引擎         | A 类覆盖 / B 类不覆盖 / C 类只创建；`--dry-run` 输出 diff                                       | 连续执行两次 `gen` → `git diff --exit-code` 为 0 |
| S5-7 | `cli`        | picocli：`gen`、`--module/--table/--name/--name-cn/--perms-prefix/--dry-run/--keep` | 一条命令生成完整域                                 |
| S5-8 | `web` + 落地验收 | 薄壳页面（选表 → 配置 → 预览 diff → 执行）；生成 `lucidx-module-demo` 并跑 7 条验收                     | **7 条验收全过**（设计 5.7）                       |

**S5 完成标志**：

| # | 验收项                 | 结果                               |
|---|---------------------|----------------------------------|
| 1 | 前端列表能查到数据           | 必过                               |
| 2 | 增删改导出可用             | 必过                               |
| 3 | 租户 A 建、B 看不到        | 必过                               |
| 4 | 无权限用户按钮不可见 + 直调 403 | 必过                               |
| 5 | 写操作进审计表             | 必过（依赖 S2-6 logging 或 v0.2 audit） |
| 6 | 重复 `gen` 无 diff     | 必过                               |
| 7 | 全新分支 30 分钟内复现       | 必过                               |

> 第 5 项注意：若 `audit` starter 排在 v0.2，此处用 `logging` starter 的结构化事件或直接断言业务表时间戳代替，**不允许跳过验收项**。

---

## S6 门禁（5 任务）

| #    | 任务                        | 关键内容                                              | 验收                              |
|------|---------------------------|---------------------------------------------------|---------------------------------|
| S6-1 | Vitest 接入                 | `test:unit` 脚本、覆盖率、CI 中跑                          | `npm run test:unit` 至少 20 个用例通过 |
| S6-2 | CI `backend` + `frontend` | Maven 缓存、npm 缓存、`-T 1C`                           | PR 触发，两 job 5 分钟内完成             |
| S6-3 | CI `e2e`                  | docker compose 起依赖 → 起三服务 → Playwright 5 条链路      | 全绿，失败可下载 trace                  |
| S6-4 | CI `codegen-drift`        | `gen --dry-run` + `git diff --exit-code`          | 故意改模板不改产物 → job 失败              |
| S6-5 | 覆盖率门禁                     | JaCoCo 只对 `common` 与 `domain` 包生效，`diff` 覆盖 ≥ 60% | 低于阈值构建失败                        |

---

## 关键路径与时序

```mermaid
flowchart LR
    T0[T0 仓库初始化] --> S1[S1 骨架]
    S1 --> S2[S2 六个 Starter]
    S2 --> S3[S3 认证与系统服务]
    S3 --> S4[S4 前端骨架]
    S2 --> S5[S5 代码生成器]
    S4 --> S5
    S4 --> S6[S6 门禁]
    S5 --> S6
```

| 说明   | 内容                                  |
|------|-------------------------------------|
| 严格串行 | T0 → S1 → S2                        |
| 可并行  | S3 与 S4 可部分并行（前端先用 mock 数据开发 5 页）   |
| 汇合点  | S5 需要 S3 的接口契约 + S4 的组件与 `useTable` |
| 收尾   | S6 依赖 S4、S5 完成                      |

**若为单人开发**，推荐顺序：T0 → S1 → S2（全部）→ S3 → S4-1~S4-6 → S5-1~S5-6 → S4-7~S4-8 → S5-7~S5-8 → S6。即把生成器核心提前，用早期版本先生成 demo 域，反向验证 S3/S4 的接口设计是否合理。

---

## 风险闸门（必须停下来评估的三个点）

| 闸门 | 位置                | 不通过怎么办                                                     |
|----|-------------------|------------------------------------------------------------|
| G1 | S1-6 组合启动         | JDK 21 / Boot 3.5.16 / Nacos 3.2.4 任一不兼容 → 回退 JDK 17，先保证能跑 |
| G2 | S3-7 写时展开         | 若关系表行数膨胀超出预期（例如单角色 > 2000 行）→ 退回"只存叶子节点 + 读时补齐一层"          |
| G3 | S5-8 第 7 条（30 分钟） | 若生成一个域超过 2 小时 → **框架核心假设不成立**，需重新评估是否继续                    |

> G3 是最终闸门。它不通过说明"快速开发"这个卖点没有兑现，此时应考虑把 LucidX 定位调整为"多租户基础平台"而非"快速开发框架"，并砍掉 S5-7/S5-8 的 Web 入口。

---

## 任务完成检查清单（每个任务提交前自查）

- [ ] 有对应的测试，且测试在无本机环境下（Testcontainers）也能跑
- [ ] 新增 starter 有 `ApplicationContextRunner` 四件套
- [ ] 新增表已加入 `ignore-tables` 或已确认带 `tenant_id`
- [ ] 新增 Mapper 跨租户方法已标 `@TenantIgnore`
- [ ] 未引入违反 R1~R6 的依赖（`mvn verify` 会拦）
- [ ] 前端新增组件未越层 import（lint 会拦）
- [ ] 涉及权限的接口已配 `@PreAuthorize`，且 `perms` 与资源树一致
- [ ] 改动生成器模板时，已重新生成并确认 `git diff` 符合预期
