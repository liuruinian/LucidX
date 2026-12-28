# LucidX

面向 SaaS 与私有化部署的 Java / Vue 多租户开发平台。首版支持 **PostgreSQL 16 + ROW**。租户边界由服务端和数据库访问层共同执行，数据范围、字段策略和菜单权限在租户内进一步收窄访问。发布状态见 [实施记录](docs/implementation/README.md)。

## 模块与请求路径

默认 Maven 聚合 35 个模块，含 11 个 Starter、4 个服务。父 POM 独立管理编译参数和插件，依赖版本由 `lucidx-dependencies` 统一管理。

```text
浏览器 → 同源 /bff → lucidx-bff:8083 → lucidx-gateway:8080 → lucidx-system:8082 → PostgreSQL
                       │                         │
                       └─ 授权码 + PKCE → lucidx-auth:8081 ← JWKS 验签
开放 API 客户端 → APISIX → 受控业务路由
```

| 目录 | 职责 |
| --- | --- |
| `lucidx-common`、`lucidx-api` | 基础类型，租户、权限、审计 SPI，服务间 Feign 契约 |
| `lucidx-starters` | Web、ORM、数据范围、审计、资源服务器、Redis、日志、网关、存储、通知和 HTTP 弹性 |
| `lucidx-services` | System、Auth、BFF 和 Gateway。仅通过契约通信 |
| `lucidx-fe` | Vue 管理台。浏览器使用 HttpOnly Cookie，写入需要 CSRF |
| `lucidx-tooling` | 测试支撑、代码生成与离线配置工具 |
| `lucidx-deploy` | Flyway 脚本、配置模板、容器编排和运维工具 |

## 本机前置条件

- JDK 21、Maven Wrapper 3.3.4（固定 Maven 3.9.16）、Node ≥ 22.12、npm、Python 3.13、PowerShell 7、Docker。运行真实栈前确认 `docker info` 可用。
- Spring Boot 4.1.3、Spring Cloud 2025.1.5、Spring Cloud Alibaba 2025.1.0.0、SAS 7.1.3、MyBatis-Plus 3.5.17、Nacos 3.2.4。Redis Cluster 用于会话、授权、限流和审计投递。
- 以下命令在仓库根目录运行。PowerShell 用 `.\mvnw.cmd` 替换 `sh ./mvnw`，遇到脚本执行策略问题可用 `npm.cmd`。运行 `npm ci` 前先关闭占用同一份 `node_modules` 的 Vite 进程。

## 一键启动八个本地容器

Linux amd64 容器模式下，在仓库根目录执行下面的命令。首轮需要拉取镜像、Maven、npm 和经校验的 Alpine 包。

```sh
python -m pip install --require-hashes -r .github/requirements.txt
python lucidx-deploy/scripts/lucidx.py quickstart up
```

在终端设置临时口令，按输出的回环地址用 `platform` 租户、`admin` 账号登录。记下 `lxdev-` 开头的项目名。
只需自动验收时用 `python lucidx-deploy/scripts/lucidx.py quickstart verify`，脚本会自动销毁本次创建的容器和卷。
手动体验的清理方式、生产配置和运行限制见[部署与值班入口](docs/ops/README.md)。

## 从干净克隆验证登录

```sh
python -m pip install --require-hashes -r .github/requirements.txt
sh ./mvnw -B -ntp -N install -f lucidx-parent/pom.xml
sh ./mvnw -B -ntp -N install -f lucidx-dependencies/pom.xml
sh ./mvnw -B -ntp -Punit-tests clean install
npm --prefix lucidx-fe ci --ignore-scripts
cd lucidx-fe
npx playwright install chromium
cd ..
python lucidx-deploy/scripts/lucidx.py stack smoke
```

这个命令启动全新的 PostgreSQL 与 Redis Cluster 容器，在回环地址的动态端口启动四个 JAR 和 Vite。它直接导入仓库中的 Nacos YAML，并用 Spring 静态服务发现连接本次实例。完成登录、会话、CSRF、跨站和退出测试后自动清理。完整业务测试用 `stack` 参数，日志位于 `.tmp/local-stack/`。APISIX 的独立签名测试需要专用网关实例，禁止连接生产库运行写入测试。

## 连接自己的开发环境

1. 将 `lucidx-deploy/env.example` 复制为受 Git 忽略的 `lucidx-deploy/.env`。先准备 PostgreSQL、开启 AOF 的 Redis Cluster 和 Nacos。创建隔离的 Nacos namespace，填写地址、账号、命名空间 ID 和分组，默认 `LUCIDX`。生成内部共享令牌和各客户端独立密钥。只有确认 Redis 数据持久化后才设置 `AUDIT_REDIS_DURABILITY_CONFIRMED=true`。
2. 在独立开发命名空间按[配置操作手册](docs/ops/README.md#nacos-配置)初始化或备份后发布。确认七个 Data ID 回读一致。不要向共用组写入开发模板。
3. 分别开终端执行 `pwsh -File lucidx-deploy/scripts/Run-LxService.ps1 -Service lucidx-system -Jar -SkipBuild`，随后按顺序替换服务名为 `lucidx-auth`、`lucidx-gateway` 和 `lucidx-bff`。此前须按上节完成构建。用 `pwsh -File lucidx-deploy/scripts/Test-LxHealth.ps1` 检查四项均为 UP。
4. System 首次启动执行 Flyway。仅在隔离开发库按 [SQL 说明](lucidx-deploy/sql/README.md) 设置 `LX_DEV_ADMIN_PASSWORD` 后执行开发种子。登录租户 `platform`，用户名 `admin`，口令由开发者设置。生产迁移不会创建该用户。
5. 执行 `npm --prefix lucidx-fe run dev`，打开 [本机登录页](http://127.0.0.1:3000/login)。Vite 代理目标端口可用 `LUCIDX_BFF_PORT` 覆盖。

## 测试与门禁

[项目补充规范](AGENTS.PROJECT.md)列出 Windows 命令和覆盖率要求。
[Java 规范核对记录](docs/standards/java-compliance-2026-12-21.md)单列机械改动、兼容问题和待回归项。
独立的质量工程对所有模块的生产与测试源码执行 Checkstyle 和 PMD。

```sh
python -m pip install --require-hashes -r .github/requirements.txt
python -m unittest discover -s .github/scripts -p "test_*.py"
python .github/scripts/check_dependency_locks.py
python .github/scripts/check_baseline.py
python .github/scripts/check_secrets.py
sh ./mvnw -B -ntp -f .github/quality/pom.xml validate
python .github/scripts/check_build_policy.py --exercise-enforcer
sh ./mvnw -B -ntp -Punit-tests clean install
python .github/scripts/check_test_reports.py --mode unit
sh ./mvnw -B -ntp clean verify "-Dlucidx.testcontainers=true"
python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD
npm --prefix lucidx-fe run type-check
npm --prefix lucidx-fe run lint
npm --prefix lucidx-fe run test:unit
npm --prefix lucidx-fe run format:check
npm --prefix lucidx-fe run build
npm --prefix lucidx-fe run test:e2e:fixtures
python lucidx-deploy/scripts/lucidx.py stack stack
```

`--base HEAD` 检查本地未提交改动。验证一组提交时换成目标分支的合并基点。完整集成门禁不允许跳过用例。CI 分开执行浏览器夹具和真实栈，真实栈固定单 worker。

## 部署、开发和授权

- [部署和运维](docs/ops/README.md) · [Kubernetes](docs/ops/KUBERNETES.md) · [故障排查](docs/ops/INCIDENTS.md)
- [升级](docs/UPGRADE.md) · [回退](docs/ROLLBACK.md) · [备份与恢复](docs/BACKUP_RESTORE.md)
- [交付清单与版本策略](docs/release/README.md) · [授权和支持](docs/release/ENTITLEMENTS.md) · [安全响应](docs/release/SECURITY.md) · [常见问题](docs/FAQ.md)
- [本地发布验收与未关闭项](docs/implementation/release-2026-12-22.md) · [本地证据复核](docs/release/README.md#本地验收复核)
- [负载与资源门禁](lucidx-deploy/perf/README.md)覆盖 k6、30 分钟持续负载、会话 CPU 采样、流式传输、Redis 拓扑和受保护的监控入口。
- 投产前按 [生产安全与签名密钥操作](docs/implementation/security.md) 配置共享 JWK Set、独立客户端密钥、可信代理和路由配额。提交前执行 `python .github/scripts/check_secrets.py --staged`。

- `pwsh -File lucidx-deploy/scripts/Build-LxImages.ps1 -Plan` 预览四个 JAR、前端产物和镜像标签。去掉 `-Plan` 后，默认使用 Maven Wrapper 打包，检查运行依赖，执行前端安装和构建，再生成五个镜像。`-Version` 只覆盖镜像标签。通用环境模板见 [cloud.env.example](lucidx-deploy/cloud.env.example)。
- Maven 私仓仅在 `-Pdeploy-internal` 下配置。用 `docs/settings.xml` 作为模板，从受控环境读取 `LUCIDX_RELEASE_REPOSITORY`、`LUCIDX_SNAPSHOT_REPOSITORY`、`LUCIDX_MAVEN_USERNAME`、`LUCIDX_MAVEN_PASSWORD`。常规构建无需发布凭据。
- [代码生成器](docs/codegen/README.md) 使用 JSON 清单，默认只预览。落盘前必须审核输出路径、资源范围与迁移编号。
- 参考 [COLA 架构规范](docs/DDD-COLA架构编程规范.md)、[能力边界](docs/implementation/comparison.md)、[历史技术方案](docs/archive/plans/LucidX-企业级SaaS多租户微服务快速开发平台技术实施方案.md) 和 [Apache-2.0 许可证](LICENSE)。
