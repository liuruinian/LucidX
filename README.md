# LucidX

LucidX 是一个**快速开发型 SaaS 多租户微服务平台基础框架**，技术栈基线为 JDK 21 LTS + Spring Boot 3.5.16 + Spring Cloud 2025.0.0 + Spring Cloud Alibaba 2025.0.0.0 + Nacos 3.2.4 + PostgreSQL 16 + Redis Cluster。

> 设计定稿见 `docs/plans/2026-12-14-LucidX-design.md`，技术栈基线见 `docs/plans/2026-12-14-LucidX-tech-stack-design.md`，API-Key 设计见 `docs/plans/2026-12-15-LucidX-apikey-design.md`，登录与认证安全设计见 `docs/plans/2026-12-16-LucidX-login-redesign-design.md`，实施进度见 `docs/plans/2026-12-14-LucidX-progress.md`。

## 当前进度

| 阶段 | 状态 |
|---|---|
| T0 仓库初始化（编辑规范 / 编排 / 私仓） | 完成 |
| S1 骨架（parent + BOM + core / dto / tenant-spi + Enforcer） | 完成 |
| S1-6 组合启动闸门（JDK 21 + Boot 3.5.16 + Nacos 3.2.4） | 通过 |
| S2-1 `lucidx-test-support`（Testcontainers / 租户隔离三断言 / ArchUnit / Entity-DO 一致性） | 完成 |
| S2-2 `lucidx-web-spring-boot-starter`（统一异常 / traceId / XSS / Jackson 口径 / 校验分组） | 完成 |
| S2-3 `lucidx-orm-spring-boot-starter`（租户拦截 / `@TenantIgnore` / 审计填充 / 行级隔离） | 完成 |
| S2-4 `lucidx-resource-server-spring-boot-starter`（安全链 / JWT 权限映射 / 租户过滤器 / 401-403 JSON） | 完成 |
| S2-5 `lucidx-redis-spring-boot-starter`（租户 Key 前缀 / JSON 序列化 / 分布式锁） | 完成 |
| S2-6 `lucidx-logging-spring-boot-starter`（MDC traceId·tenantCode / 结构化日志 / Logbook） | 完成 |
| S2-7 `lucidx-gateway-spring-boot-starter`（按租户限流 / 伪造头剥离 / 灰度标记） | 完成 |
| S2-8 租户表与 ignore-tables 一致性自检 | 完成 |
| S2-9 ArchUnit 全量接入 | 完成 |
| S3-1 `V1__baseline.sql`（七张表 + 部分唯一索引） | 完成 |
| S3-2 平台基础资源树种子（现为 1 DIR + 6 MENU + 23 BUTTON + 60 API） | 完成 |
| S3-3 `lucidx-api-system`（三个 Feign 契约 + 快照 DTO + 失败关闭兜底） | 完成 |
| S3-4 `lucidx-system` 骨架（COLA 四层 / Flyway 启动迁移 / 内部接口鉴权） | 完成 |
| S3-5 租户域（聚合 + 网关 + 用例 + `/system/tenant` + 内部契约实现） | 完成 |
| S3-6 用户域（BCrypt 密码 / 角色绑定 / 隔离三断言 / 内部登录快照） | 完成 |
| S3-7 角色域（写时展开 / 差集预览 / G2 闸门 / V2 迁移） | 完成 |
| S3-8 资源域（树 CRUD / 权限池 / 按 JWT 过滤的导航树） | 完成 |
| S3-9 认证服务（SAS 1.5.8 / 密码+授权码+客户端凭证+刷新 / Redis 授权存储） | 完成 |
| S3-10 网关服务（JWT 验签 / Caffeine+Redis 黑名单 / 按租户限流） | 完成 |
| S4-1 前端工程初始化（Vite 8 / Vue 3.5 / TS 6 / 分层边界 / Vitest） | 完成 |
| S4-2 设计令牌（primitive / semantic / light-dark / reset / appearance） | 完成 |
| S4-3 `ui/` 组件体系（Reka UI + 8 个 `Lx*` 组件 + Vitest） | 完成 |
| S4-4 `data/` + `patterns/` + `useTable`（TanStack Table / 分页 / 筛选 / 页面头 / 空态） | 完成 |
| S4-5 布局与动态路由（BasicLayout / 侧栏 / menuStore / 缓存重建 / catch-all） | 完成 |
| S4-6 登录与请求层（登录页 / auth store / axios / 401 单飞 / v-perm） | 完成 |
| S4-7 五个业务页（租户/用户/角色/资源/字典 + 角色资源树） | 完成 |
| S4-8 Playwright E2E（登录导航 / 租户角色用户全链路） | 完成 |
| 登录与认证安全重装（独立 BFF / PKCE / HttpOnly Cookie / Redis 会话 / 限流审计） | 完成 |
| UI 视觉重构（Framed Sheet Workspace / IBM Plex / light-dark / 响应式） | 完成 |
| 字典域完整落地（双表 / COLA / CRUD / 批量 / CSV / useDict） | 完成 |
| API-Key 模块（三表 / Secret AES-GCM / APISIX HMAC + ACL / 路由同步 / 调试） | 完成 |
| 全局物理删除改造（V5 迁移 / 移除 del_flag / DO·Starter·SQL·测试收敛） | 完成 |
| 菜单管理体验优化（原资源管理：树表展开折叠 / 剪枝筛选 / 类型感知表单 / nav visible 过滤） | 完成 |
| “资源管理”重命名为“菜单管理”（/system/menu + system:menu:* + V6 迁移） | 完成 |
| SQL 脚本整理（V1~V6 合并为最终单基线 / 平台租户·字典·资源三种子 / 开发库历史对齐） | 完成 |
| 共享库多租户 SaaS 改造（产品包管理 / 租户产品包配置 / 联系人·域名·额度 / 自动同步与超权清理 / V2 迁移） | 完成 |
| S5 ~ S6 代码生成器 / CI 门禁 | 未开始 |

## 模块结构

```text
LucidX/
├── lucidx-parent/                    父 POM：编码、编译插件、Enforcer 规则、私仓
├── lucidx-dependencies/              BOM：唯一版本锁定点
├── lucidx-common/
│   ├── lucidx-core/                  R / ServiceException / ErrorCode / 常量 / 雪花 ID / trace 上下文
│   ├── lucidx-dto/                   PageQuery / PageResult / BaseVO / BaseCmd
│   └── lucidx-tenant-spi/            LxTenant / TenantContextHolder / @TenantIgnore / 隔离策略 SPI
├── lucidx-api/
│   └── lucidx-api-system/            租户/用户/权限 Feign 契约 + 认证快照 DTO + 失败关闭兜底
├── lucidx-tooling/
│   └── lucidx-test-support/          PG 容器基类 / 租户隔离三断言 / ArchUnit 规则集 / Entity-DO 一致性
├── lucidx-starters/
│   └── lucidx-web-spring-boot-starter/  统一异常 / traceId / XSS / Jackson 口径 / 校验分组
│   └── lucidx-orm-spring-boot-starter/  租户行级拦截 / @TenantIgnore / 审计填充 / 隔离策略
│   └── lucidx-resource-server-spring-boot-starter/  JWT 权限映射 / 租户上下文 / 401·403 统一响应
│   └── lucidx-redis-spring-boot-starter/  租户 Key 前缀 / JSON 序列化 / 分布式锁
│   └── lucidx-logging-spring-boot-starter/  MDC traceId·tenantCode / 结构化日志 / Logbook
│   └── lucidx-gateway-spring-boot-starter/  按租户限流 / 伪造头剥离 / 灰度标记
├── lucidx-services/
│   └── lucidx-system/                系统服务（COLA 四层，:8082，Flyway 启动迁移）
│   └── lucidx-auth/                  授权服务（:8081，SAS 1.5.8 签发 JWT / Redis 授权存储）
│   └── lucidx-bff/                   前端会话 BFF（:8083，PKCE / HttpOnly Cookie / Redis 会话 / 业务代理）
│   └── lucidx-gateway/               统一入口（:8080，SCG 路由 / JWT 验签 / 黑名单 / 限流）
├── lucidx-fe/                        Vite 8 + Vue 3.5 + TS 6 + Reka UI + TanStack Table + Axios 前端工程
└── lucidx-deploy/                    docker compose / Nacos 配置模板与发布脚本 / 启动脚本
```

## 构建

```powershell
# 首次：父 POM 与 BOM 必须先入库到本地仓库（模块通过 import 引用 BOM）
mvn -N install -f lucidx-parent/pom.xml
mvn -N install -f lucidx-dependencies/pom.xml

# 全量构建 + 单测 + 覆盖率
mvn verify

# 需要真实 PostgreSQL 的 Testcontainers 用例（默认跳过）
mvn verify -Dlucidx.testcontainers=true
```

构建自带六条硬规则的子集校验：`lucidx-core` / `lucidx-dto` / `lucidx-tenant-spi` 一旦引入 Web / ORM / 缓存框架或任一 starter，构建立即失败并打印规则名（R1 / R6）；`lucidx-system` 禁止依赖其他服务模块（R4）。

## 前端开发

```powershell
cd lucidx-fe
Copy-Item .env.example .env.local
# 浏览器不读取 OAuth2 客户端密钥；令牌由 BFF 管理
npm ci
npm run dev          # http://127.0.0.1:3000，/bff 同源代理到 BFF :8083

npm run lint
npm run type-check
npm run test:unit
npm run format:check
npm run build
```

E2E 需要先启动 bff/auth/system/gateway，并设置 `E2E_PASSWORD`（必填），然后运行 `npm run test:e2e`。`E2E_TENANT_CODE` / `E2E_USERNAME` 默认 `platform` / `admin`。

前端通过 `eslint-plugin-boundaries` 限制 `ui/` 直接依赖 `api/` 或 `stores/`；业务请求统一经由 `data/`、`patterns/` 与 `views/` 组织。`ui/` 已提供 `LxButton`、`LxInput`、`LxInputNumber`、`LxSelect`、`LxDialog`、`LxDrawer`、`LxSwitch`、`LxDatePicker`、`LxIcon`、`LxStatusTag`；`data/` 与 `patterns/` 已提供 `LxDataTable`、`LxPagination`、`LxFilterBar`、`LxPageHeader`、`LxEmptyState`，查询参数由 `useTable` 统一拼装。`BasicLayout`、递归侧栏、`menuStore` 与动态路由注册已接通，硬刷新会从 sessionStorage 缓存重建路由。登录、BFF Cookie 会话恢复、axios 401 单飞刷新与 `v-perm` 已接入；浏览器不再持久化 Access/Refresh Token，也不读取 OAuth2 client secret。租户、用户、角色、菜单管理、产品包管理、字典、API Key 七页均走真实后端 API；租户页支持联系人/联系电话/绑定域名/账号额度/过期时间与产品包配置，产品包管理按菜单展开资源闭包并自动同步租户权限池与超权角色授权；字典域提供独立类型/字典项双表、CSV 导入导出、批量启停/删除与 `useDict` 5 分钟缓存；API Key 页提供密钥列表与 API 路由双页签、绑定/解绑、API 授权、Secret 轮换、签名工具与受控请求调试。

样式采用两阶 Design Token：组件与页面只使用 `--c-*`，`--p-*` 仅在 `styles/tokens/` 内使用；根节点 `data-theme="light|dark"` 控制明暗主题，`appearance` store 负责持久化和系统偏好初始化。当前视觉方向为 **Framed Sheet Workspace**：浅色框架、白色工作页、24px 网格、IBM Plex Sans/Mono、近黑主操作与青蓝状态强调；登录页、工作台、菜单管理页和移动导航已统一重构。

## 本地运行

基础设施**直接使用云端共享环境**（Nacos / PostgreSQL / Redis Cluster），本地 `docker compose` 仅作离线兜底。

```powershell
# 1. 准备本地环境变量（凭据只放这里，.env 已被 git 忽略）
Copy-Item lucidx-deploy/env.example lucidx-deploy/.env
# 填写 NACOS_* / DB_* / REDIS_*，以及 API-Key 所需的
# APISIX_ADMIN_URL / APISIX_ADMIN_KEY / APISIX_GATEWAY_URL /
# LUCIDX_APIKEY_MASTER_KEY（Base64 32 字节）后：

# 2. 把 Nacos 配置模板发布到远端 namespace / group
powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\nacos\Publish-NacosConfig.ps1

# 3. 启动单个服务（脚本会把 .env 载入进程环境）
powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Run-LxService.ps1 -Service lucidx-system
powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Run-LxService.ps1 -Service lucidx-bff

# 健康检查
curl http://127.0.0.1:8082/actuator/health
curl http://127.0.0.1:8083/actuator/health
```

API-Key 联调前先启动本地 kind APISIX 集群并做端口转发：

```powershell
cd lucidx-deploy\apisix-cluster
powershell -ExecutionPolicy Bypass -File .\load-images.ps1
powershell -ExecutionPolicy Bypass -File .\deploy.ps1 -SkipCrds
powershell -ExecutionPolicy Bypass -File .\port-forward.ps1 -Detach
```

Admin API 默认 `http://localhost:9180`，网关默认 `http://localhost:9080`；`APISIX_ADMIN_KEY` 从 `lucidx-deploy/apisix-cluster/01-secret.yaml` 的本地开发值注入，生产环境必须替换并只通过环境变量提供。

离线兜底：

```powershell
cd lucidx-deploy; docker compose up -d; docker compose ps
```

## 中文与编码约定（零乱码清单）

中文乱码在 Windows 上几乎总是「某处按 GBK 解了一次」造成。各环节的强制约定如下，新增工具/脚本必须对齐：

| 环节 | 规则 | 落点 |
|---|---|---|
| 源文件 | 一律 UTF-8 无 BOM，换行 LF | `.editorconfig`（`charset = utf-8`）+ `.gitattributes` |
| 读取文件 | 禁止裸用 `Get-Content -Raw`（PS 5.1 按 ANSI/GBK 解码）；用 `[IO.File]::ReadAllText($p, [Text.Encoding]::UTF8)` | `Publish-NacosConfig.ps1` |
| HTTP 表单 | 用 `[Uri]::EscapeDataString`（按 UTF-8 百分号编码）+ 以 `byte[]` 发送 + `charset=UTF-8` | `Publish-NacosConfig.ps1` |
| HTTP 响应 | 显式 `WebClient.Encoding = UTF8`，不依赖响应头与控制台代码页 | `Publish-NacosConfig.ps1` |
| 写回校验 | 发布后回读配置并与本地做**逐字节比对**，不等即失败 | `Publish-NacosConfig.ps1` |
| `.ps1` 脚本 | 只写 ASCII（PS 5.1 把无 BOM 的 UTF-8 脚本按 ANSI 解析，注释里的中文会破坏引号配对） | 全部 `*.ps1` |
| JVM / 构建 | `-Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8`；Maven `sourceEncoding=UTF-8`、`-encoding` | `lucidx-parent/pom.xml` |
| 数据库 | 库编码 UTF8（`POSTGRES_INITDB_ARGS`），JDBC 默认 UTF-8 | `docker-compose.yaml` |
| 静态检查 | 提交前跑一遍编码扫描（BOM / 非法 UTF-8 / U+FFFD / 二次编码残留） | `lucidx-deploy/scripts/Test-TextEncoding.ps1` |

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\lucidx-deploy\scripts\Test-TextEncoding.ps1
# 输出 OK: no encoding problem found. 才允许提交 / 发布
```

> 排查心法：乱码一定是「写入时的字节序列」与「读取时声明的编码」不一致。先确认文件本身字节是否合法 UTF-8，再逐层确认读它的人声明了什么编码——不要从看到的乱码字符反推。

## 约定（务必遵守）

- 版本只在 `lucidx-dependencies` 里锁，子模块 POM **不写版本号**。
- 凭据只走环境变量（`${ENV_VAR:}`），配置仓与代码里不留明文。
- Nacos 使用 LucidX 专用 namespace（`fceb1802-2d87-4b72-aaf8-3720c6b1df9a`）/ group（`LUCIDX`），Data ID 按设计命名：`application-common.yaml` / `shared-db.yaml` / `shared-redis.yaml` / `lucidx-system.yaml`。
- 前端权限只负责"不显示注定 403 的按钮"，**唯一安全防线是后端 `@PreAuthorize`**。
