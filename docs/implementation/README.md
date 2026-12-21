# 分阶段实施记录

起点为 `083e9db`，基线修复分别对应 `41b077d`、`f9cb2f6`。已提交部分可用 `git show --stat <提交>` 查看。收到后续工作准则后停止创建提交，后续阶段保留在工作区。各阶段本地证据目录 `.tmp/verification/s<阶段>-workspace/` 保存 `files.txt`、`changes.diff`、源码摘要和本次验证结果，不包含用户新增的工作准则文件。这里记录实际执行的验证，CI 配置和待执行项目不作为验收结果。当前商业发布判定为 **No-Go**。

## 基线修复

- 前端恢复路由依赖注入，修正会话版本断言并按已有 Prettier 规则格式化。原检出因 Vite 占用原生二进制导致 npm ci 失败，改在相同 commit 的干净副本执行。类型检查、lint、155 个单测、格式、构建和 14 个 UI 夹具通过。
- System 手动构造 MyBatis 工厂遗漏 ORM 配置，已恢复执行所有 ConfigurationCustomizer。真实库 TRACE 测试从暴露字段变为通过。四个健康检查在动态端口启动应用并校验顶层状态，外部部署检查仍可通过 `-Dlucidx.integration.enabled=true` 追加。
- 后端原基线 500 个单测通过。完整验证曾因SQL 日志脱敏未生效及默认跳过健康检查失败。修复后 `mvn -B -ntp -T 4 clean verify -Dlucidx.testcontainers=true` 通过。另一次并行清理与打开的 JAR 冲突，顺序重建测试支撑模块后，`check_test_reports.py --mode integration --coverage --base 083e9db` 汇总 676 个测试、0 跳过、增量行覆盖率 74.2%。
- 无迁移，无生产数据操作。应用回退使用上个版本制品，回退到起点会重新引入日志风险，必须禁止 MyBatis TRACE。

## 阶段 0 · 工程治理

- 变更涉及根 POM、README、架构与产品文档、四个服务的引导配置、Nacos 模板、镜像和健康脚本、CI、前端 E2E、Web Starter、字典导出。对标范围见[平台能力取舍](comparison.md)。
- 所有服务的配置和发现默认分组均为 `LUCIDX`。兼容旧分组时显式设置 `NACOS_GROUP` 并发布成套配置。重新发布服务模板后核对服务标记。未向任何已有 Nacos 实例写入数据。
- 开发引导账号从 `LX_DEV_ADMIN_PASSWORD` 读取口令。没有变更 V1～V6 和 Flyway 种子。开发脚本仅用于隔离开发库，严禁在存量生产数据库执行。
- 已有手动 MockMvc 测试绕过了真实 MVC 转换器。新测试在普通 Boot 上下文验证 Long 输出和缺失策略时隐藏字段。字典导出单独使用可写事务，保证 outbox 写入与业务一致。
- 回退时共同恢复旧版本服务和对应的 Nacos 配置，保留原分组直到兼容窗口结束。注意旧版本在真实 MVC 链路存在长整数精度和字段保护问题。
- 真实浏览器里会话版本和有效期按十进制字符串输出。兼容旧 BFF 的前端仍可解析数字。OAuth 协议自己的 `expires_in` 保持数字。套餐编辑等待菜单加载，重试时保留已有授权。权限变化触发 `1103` 且必须重新登录。当前的角色和用户用例使用隔离企业账号，平台账号另验证新建租户。自动为新租户交付管理员在阶段 3 验收。
- Maven 发布改为显式启用 `deploy-internal`。镜像构建移除了跳过测试选项。APISIX 本机演示集群的 Admin、Dashboard、Grafana 凭据改由 `inject_secrets.py` 通过标准输入供应。设置方式见 [APISIX 部署说明](../../lucidx-deploy/apisix-cluster/README.md)。已提交过的凭据仍须持有人轮换。未改动历史提交，未连接现有集群，模板验证不代表在线发布。
- Web Starter 暂用 Spring 仍支持的 Jackson 2 MVC 转换器对接现有字段保护模块，后续升级移除该转换器前必须迁移模块并重跑真实 MVC 隐藏字段用例。
- 验证命令见 [README 测试清单](../../README.md#测试与门禁)。`python -m unittest discover -s .github/scripts -p "test_*.py"` 通过 44 项。基线和构建策略检查、真实 Enforcer 正反场景及镜像 `-Plan` 通过。`mvn -B -ntp -T 4 -Punit-tests clean install` 通过 503 项，`mvn -B -ntp -T 4 clean verify -Dlucidx.testcontainers=true` 通过 680 项，均无跳过。相比起点的增量行覆盖率 77.3%，相比阶段起点 100%。前端类型、lint、157 个单测、格式、构建与 14 个夹具通过。隔离四服务 `run_local_stack.py stack` 全部 9 项通过。并行执行另一轮 Maven 时曾出现套餐预览超时，浏览器自动重试通过。将浏览器任务和 Maven 重负载拆开复验。
- 先前并发时也发生过浏览器初始化超时。已设置 CI 禁止 `only` 且重试才通过仍报错。严格模式下隔离复验 14 个夹具和 9 个四服务用例全部首轮通过，无未处理会话异常。
- 用 `git checkout-index --all --prefix=.tmp/s0clone/` 复制暂存源文件并同步严格模式的 Playwright 配置。独立目录从 `npm ci --prefer-offline`、安装父 POM 和 BOM、串行 `mvn -B -ntp -Punit-tests clean install` 至四服务 9 项 E2E 结束约 6 分 36 秒，其中 Maven 全模块耗时 4 分 23 秒。已缓存第三方依赖、浏览器与 Docker 镜像。这里采用真实 PostgreSQL 和单节点全槽 Redis Cluster，配置来源为本地 YAML，未验证公网冷缓存、Nacos 服务端或多节点故障切换。

## 阶段 5.0 · 优化前采样

基线为阶段 0，执行顺序按实施方案第 6 节。新增 [k6 运行说明与数据集](../../lucidx-deploy/perf/README.md)、采样与判定脚本、4 项门禁测试，复用隔离启动器。`python lucidx-deploy/perf/run_load.py mixed --seconds 120 --vus 5` 退出码 0，业务错误率 0。机器为 Windows、Java 21.0.10、Docker PostgreSQL 16 和单主全槽 Redis 7.4，每个 JVM 可见 2 核、最大堆 512 MiB。运行时已有未提交的压测代码及并行安全改造，因此报告标记 `dirty`。四个 JAR 摘要已逐个对照 `73be167` 的实测制品并全部匹配。

| 场景 | 样本 | p95 毫秒 | p99 毫秒 |
| --- | ---: | ---: | ---: |
| 登录 | 58 | 1413.7 | 1419.2 |
| 会话 | 1378 | 5.8 | 9.9 |
| 角色列表 | 1378 | 20.8 | 28.2 |
| 权限密集用户列表 | 1378 | 248.7 | 315.6 |
| 深页审计 | 1378 | 77.2 | 106.5 |
| 并发审计导出 | 1038 | 107.5 | 129.2 |
| 用户导出 | 346 | 304.9 | 414.0 |

5 次采样都观测到 10 个数据库客户端连接，Redis 全实例 SET 增量 7,360 次。[原始汇总](benchmarks/pre-optimization.json)包含 p95/p99、线程与内存采样。[低配额探针](benchmarks/rate-before.json)通过 3 项请求，限流 15 项。尚未据此确定生产 SLO。该两分钟记录不代替 30 分钟稳定性验收。

没有迁移或线上配置影响。回退时移除压测脚本并恢复隔离启动器即可。不得在共享库执行造数脚本。

## 阶段 1 · 生产安全

在 `062677f` 基础上实施。工程改动集中在 `lucidx-core` 的配置和代理地址校验、Gateway Starter 与网关服务、Auth 签名与客户端标识、BFF 的 issuer 与 Cookie、System 会话入口、四服务 YAML、Nacos 路由、部署变量模板、验收脚本、前端回归和 CI。完整文件清单见本地 `s1-workspace/files.txt`。

- [生产配置、密钥轮换与回退](security.md)列出各服务所需的独立密钥、启用的环境、三个轮换文件及生效次序。本阶段不修改 Flyway 迁移。旧随机客户端主键对应的刷新会话可能需要重新登录。
- 四服务统一要求生产环境存在各自的配置标记和内部令牌。Auth 只发布公钥，跨副本共享授权记录。BFF、Gateway、System 校验 issuer。Gateway 使用已认证身份计数，公开请求只接受已验证代理链，Redis 故障与令牌无效分别处理。
- 会话版本检查扩展到 `/system/**`。角色授权完成后第一次角色列表刷新即返回 1103。已将浏览器检查提前到这次响应，保留重新登录和最终用户权限收窄的断言。控制台写权限与平台全租户只读边界不变。每次业务请求增加一次租户快照读取，计入阶段 5 的复测。
- 扫描工作树和临时 Git 索引的测试覆盖密钥材料、密码、邮件凭据、云端点、URL 明文与诊断脱敏。扫描属于静态规则，不能证明历史记录和运行日志不存在所有秘密。未重写历史或连接真实端点。原凭据如曾用于真实环境仍须管理员轮换。
- `docker compose config --quiet` 在隔离配置中验证云端模板、开发模板和空密钥拒绝路径。阶段 6 另做运行验证。`python -u lucidx-deploy/perf/run_load.py rate` 仅调整临时 System 配额，18 个请求中 3 个获准、15 个收到 429。

| 阶段 1 验证命令 | 实测结果 |
| --- | --- |
| `python .github/scripts/check_secrets.py`、`python -m unittest discover -s .github/scripts -p 'test_*.py'` | 工作树零违规，55 项检查通过。暂存区由隔离的临时 Git 仓库执行正反例。 |
| `mvn -B -ntp -T 4 -Punit-tests clean install`、`check_test_reports.py --mode unit` | 530 项通过，0 跳过。 |
| `mvn -B -ntp -T 4 clean verify "-Dlucidx.testcontainers=true"`、`check_test_reports.py --mode integration --coverage` | 集成模式共 710 项，0 跳过。以 `083e9db` 和 `062677f` 为基点，改动行覆盖率分别为 90.9% 和 92.9%。包含独立 Auth 实例签发、交叉验签、同一 Redis 读取授权、重启与轮换。 |
| `python .github/scripts/check_build_policy.py --exercise-enforcer`、`python .github/scripts/check_baseline.py`、`git diff --check` | 通过。 |
| `python -u lucidx-deploy/scripts/verify_production.py` | 真实 Auth JAR 离线签名文件生成与轮换通过，四个独立 JAR 都因缺少内部令牌而拒绝生产启动。 |
| 在 `lucidx-fe` 执行 `npm.cmd run` 的 `type-check`、`lint`、`test:unit`、`format:check`、`build`、`test:e2e:fixtures` | 157 个单元用例与 14 个浏览器夹具通过，类型、静态、格式和生产构建通过。 |
| `python -u lucidx-deploy/scripts/run_local_stack.py stack` | 全新 PostgreSQL、单主全槽 Redis Cluster、四服务和浏览器，9 项全部通过。旧会话版本 1103、重复登出 401、Redis 暂停 503 与 Retry-After、恢复后重新通过鉴权均已在这套临时实例上复核。 |

## 阶段 2 · 代码生成器与授权验证

在阶段 1 的绿色工作区上实施。文件集中在 [lucidx-codegen](../../lucidx-tooling/lucidx-codegen)、父级聚合与 BOM、[示例清单与 golden](../codegen/README.md)、[CI 漂移检查](../../.github/scripts/check_generated_artifacts.py)、权限 SPI、System 注册和测试、Audit Starter、重复执行种子、隔离启动脚本及基线文档。完整文件清单见本地 `s2-workspace/files.txt`。

- CLI 不依赖 Spring Boot 启动。将新增的 Picocli、JSON Schema 校验器和由 Boot BOM 管理的 FreeMarker 限定在生成工具，实际运行使用 Java 21 可执行 JAR。可在[使用说明](../codegen/README.md)查看 dry-run、显式覆盖、冲突处理、手工接入与回退步骤。
- 既有重复执行种子和开发管理员初始化脚本原会向管理员授予所有新资源。改为明确的基础资源列表，回归测试先重现新增资源被自动授予。已有授权不被静默删除。已部署系统需单独复核存量角色。
- 完整应用测试发现 System 只有测试配置开启了方法级鉴权。阶段 1 的实际 JAR 允许只有角色列表权限的用户读取组织列表。已在 `LxSystemApplication` 启用方法鉴权，保留应用上下文回归和真实 HTTP 反例。回退示例业务时仍应保留此安全修复。
- 独立服务原无法装配审计切面。核对本地 JAR 和 [Spring Boot JDBC](https://docs.spring.io/spring-boot/api/java/org/springframework/boot/jdbc/autoconfigure/DataSourceTransactionManagerAutoConfiguration.html)、[Hibernate](https://docs.spring.io/spring-boot/api/java/org/springframework/boot/hibernate/autoconfigure/HibernateJpaAutoConfiguration.html) 的类型后更新自动配置顺序。真实 Feign 调用还暴露了请求路径在拦截时尚未拼接客户端基路径的问题。令牌仅发给指定 System 服务、契约、基地址和 GET 快照路径，测试覆盖六种错误目标。
- 本阶段不改 V1 至 V6 或正式数据库。V10、资产页面与独立库存服务在隔离副本验证，主工作区在阶段 3 按序启用 V7 至 V10。独立服务的权限端点使用本机 HTTP 测试替身，实际经过 Feign、JWT 验签、真实 PostgreSQL 与审计表，未接生产 Nacos。独立服务的内部令牌、签发方、服务发现和网关入口需按生成清单显式配置。

| 阶段 2 验证命令 | 实测结果 |
| --- | --- |
| `python .github/scripts/check_secrets.py`、`python -m unittest discover -s .github/scripts -p 'test_*.py'`、`check_baseline.py`、`check_build_policy.py`、镜像 `-Plan` 与 `git diff --check` | 扫描 1038 个文件，零违规。62 个脚本测试通过，基线与边界一致。 |
| `mvn -B -ntp -T 4 -Punit-tests clean install`、`check_test_reports.py --mode unit` | 572 项通过，0 跳过。 |
| `mvn -B -ntp -T 4 clean verify "-Dlucidx.testcontainers=true"`、`check_test_reports.py --mode integration --coverage` | 755 项通过，0 跳过。相对 `083e9db`、`062677f` 的改动行覆盖率分别为 92.9%、94.2%。 |
| 生成资产后的独立 `lucidx-fe` 目录中执行 `npm.cmd ci --prefer-offline` 与 `npm.cmd run` 的 `type-check`、`lint`、`test:unit`、`format:check`、`build`、`test:e2e:fixtures` | 类型、静态、格式和生产构建通过，159 个单测和 14 个夹具全部通过。 |
| `mvn -B -ntp -pl lucidx-tooling/lucidx-codegen -am package`、`python -u .github/scripts/check_generated_artifacts.py --standalone` | 39 个 CLI 测试通过。全新目录的 28 个文件与 golden 相符，二次生成无变化，手改 A 被拒绝，B/C 内容保留。8 个前端文件在生成与测试目录均与黄金摘要一致。隔离的临时构建含资产、库存与库存契约，System 266 项、库存服务 12 项、契约 1 项，无失败或跳过。 |
| `python .github/scripts/check_build_policy.py --exercise-enforcer`、`python -u lucidx-deploy/scripts/verify_production.py` | Maven Enforcer 正反场景通过。离线密钥切换通过，未提供内部令牌时 4 个生产服务均拒绝启动。 |
| `python -u lucidx-deploy/scripts/run_local_stack.py stack` | 四服务 9 项浏览器用例全部首轮通过。最小权限用户访问获准列表 200、未授权列表 403，版本变化后拒绝旧令牌，重复登出与 Redis 暂停、恢复探针通过。 |
