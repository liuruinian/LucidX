# 分阶段实施记录

起点为 `083e9db`，基线修复分别对应 `41b077d`、`f9cb2f6`。已提交部分可用 `git show --stat <提交>` 查看。经用户授权，按验证时保存的源码快照分别提交安全加固 `7889546`、生成器 `b2890e8`、SaaS 公共能力 `1df87b5` 和可选扩展 `b28927c`。阶段 5 的[本地性能复验](performance-2026-12-22.md)已在隔离环境通过。各阶段本地证据目录 `.tmp/verification/s<阶段>-workspace/` 保存 `files.txt`、`changes.diff`、源码摘要和本次验证结果，不包含用户新增的工作准则文件。这里记录实际执行的验证，CI 配置和待执行项目不作为验收结果。当前商业发布判定为 **No-Go**。

## SaaS 成熟化阶段 B · 管理体验与可访问性

2026-12-24 在阶段 A 基线 `61ca714` 上实施。改动覆盖移动抽屉焦点管理、reduced-motion 静态加载播报、工作台信息架构、列表 URL 状态、服务端排序、滚动记忆、筛选空态与设计系统文档。未修改 Flyway 或外部 API 契约；排序复用既有 `PageQuery.orderBy/orderDirection`，在 System 内部 gateway 与 mapper 增加白名单和稳定次级排序。

- 移动抽屉具备 `inert`、`aria-hidden`、对话框语义、焦点陷阱、Escape 恢复、背景滚动锁定和路由后的焦点迁移。
- 工作台标注指标租户范围，优先显示角色名称，并持久化固定与最近访问快捷入口。
- 核心列表恢复筛选、分页、排序和滚动位置；同路由多表 URL 状态相互隔离，API Key 页签可分享与前进/后退。
- 用户、角色、租户、产品包、API Key、OpenAPI 路由、资产、文件和站内消息支持真实服务端排序；非法字段回退到稳定默认顺序。
- 独立审查的 10 项 Important 问题全部修复并保留 RED→GREEN 回归；3 项 Minor 问题记录待后续治理。

| 本阶段本机执行的检查 | 实测结果 |
| --- | --- |
| `npm.cmd --prefix lucidx-fe run type-check`、`lint`、`test:unit`、`format:check`、`build`、`test:e2e:fixtures` | 类型、Lint、格式和生产构建通过；61 个测试文件、342 项单测与 15 条浏览器夹具全部通过。 |
| `mvnw.cmd -B -ntp -pl lucidx-services/lucidx-system -am test -Dlucidx.testcontainers=true` | System 及依赖模块 473 项测试通过，0 失败、0 错误、0 跳过。 |
| `mvnw.cmd -B -ntp -f .github/quality/pom.xml validate` | PMD 与 Checkstyle 通过，0 Checkstyle 违规。 |
| `python .github/scripts/check_secrets.py`、`check_baseline.py`、`git diff --check` | 扫描 1586 个文件零违规；基线与空白检查通过。 |
| `python -m unittest discover -s .github/scripts -p 'test_*.py'` | 180 项运行，3 项因本机缺少 `pwsh` 报环境错误；其余通过，未修改测试或门禁。 |

阶段 B 已提交为 `bdeffcc`；未推送、未创建分支或合并，工作区保留在 `feat/lucidx-saas-platform`。

## SaaS 成熟化阶段 C · 运维与开发者闭环

2026-12-24 在阶段 B 基线 `bdeffcc` 上实施，2026-12-25 完成独立评审修复与复验，Phase C 已提交到 `feat/lucidx-saas-platform`。改动覆盖 API-Key 版本化主密钥与租约安全维护、敏感读取审计与防篡改归档、API Key 认证的开发者门户、通知类型/偏好/未读/渠道状态，以及文件搜索、详情、安全预览和可取消上传。Flyway 仅追加 V18～V23；ROW 仍为唯一声明的隔离模式，OpenAPI 不使用 BFF 浏览器会话。

- API-Key Secret 支持 `AK:v1` 与 `AK:v2:<keyId>` 信封、历史密钥解密、游标分批重加密/校验/回滚、连续轮换和显式 v2→v1 降级；活跃 APISIX 同步租约不会被维护任务改写，也不会触发远端凭据替换。
- 敏感读取审计支持采样、保留期、fail-open/fail-closed 与归档策略；高风险读取使用可写事务，保证审计 outbox 与读取结果原子提交。V19 按租户生成 SHA-256 哈希链，校验正文、前序哈希、序列、身份列、锚点正文和创世锚点，并提供租户范围导出；历史回填由有界后台任务执行。
- `/openapi/developer/**` 使用独立 APISIX 兼容 HMAC 安全链，验证 AppKey、绑定用户、租户状态、时间偏移、签名和跨实例原子重放；仅展示该密钥的档案与授权路由。浏览器门户通过 `X-Lx-Date` 传递同一签名日期，外部 APISIX 客户端仍使用标准 `Date`；管理台仍使用 BFF HttpOnly Cookie + CSRF。
- 通知中心支持类型/已读状态筛选、未读徽标、每批最多 1000 条的批量已读、按渠道与类型保存偏好，以及当前用户的 IN_APP/SMTP/WEBHOOK 投递状态。偏好只影响后续入队，不撤回已排队投递；渠道摘要使用分组聚合和 recipient/channel/state 索引。
- 文件管理支持关键字/类型筛选、元数据详情、严格 UTF-8 文本与 PNG/JPEG 预览、上传进度/取消/重试；预览在对象读取后复验大小、SHA-256、媒体类型和内容，并返回 `nosniff`、`no-store` 与限制性 CSP。
- 代码生成模板与 golden 同步阶段 B 的服务端排序、URL 状态和筛选回显能力，避免重新生成时回退已验收行为。

迁移顺序为先应用 V18～V23，再部署使用新列/表的服务。密钥切换先保持 `versioned-envelope-enabled=false` 并登记旧密钥为 `v1`，完成校验和批量重加密后再启用 v2 写入；旧密钥保留至校验与回退窗口结束。应用回退前必须调用 `/system/apikey/secret-maintenance/downgrade`，携带上一批返回的 `afterId` 直到 `scanned < limit`，再运行校验并确认所有目标密文恢复为 `AK:v1`。随后才可回退应用；V18～V23 对象、密文修订与审计归档历史必须按批准的证据窗口保留，禁止直接删除迁移对象。

| 本阶段本机执行的检查 | 实测结果 |
| --- | --- |
| 阶段 C 聚焦后端套件 | 49 项通过，0 失败、0 错误、0 跳过。 |
| `mvnw.cmd -B -ntp clean verify -Dlucidx.testcontainers=true` | 全仓库真实容器构建通过；集成模式汇总 1309 项，0 失败、0 错误、0 跳过。 |
| `python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD` | 必需套件与覆盖率门禁通过；改动 Java 行覆盖率 83.8%，`lucidx-audit-spi` 模块行覆盖率 73.6%。 |
| `python .github/scripts/check_generated_artifacts.py --require-installed --standalone` | 28 个生成文件的幂等、漂移与所有权通过；临时独立构建 System 528、Stock 12、契约 1，全部通过。 |
| `npm.cmd --prefix lucidx-fe run type-check`、`lint`、`test:unit`、`format:check`、`build`、`test:e2e:fixtures` | 类型、Lint、格式和生产构建通过；68 个测试文件、368 项单测与 18 条浏览器夹具全部通过。 |
| `mvnw.cmd -B -ntp -f .github/quality/pom.xml validate` | PMD 与 Checkstyle 通过，0 Checkstyle 违规。 |
| `python .github/scripts/check_secrets.py`、`check_baseline.py`、`git diff --check` | 扫描 1659 个文件零违规；基线与空白检查通过。 |
| `python -m unittest discover -s .github/scripts -p 'test_*.py'` | 180 项运行，3 项因本机缺少 `pwsh` 报环境错误；其余 177 项通过，未修改测试或门禁。 |

最终独立评审发现 4 项 Critical、7 项 Important，均在本轮一次修复流程中以 RED→GREEN 回归覆盖并通过全量复验；3 项 Minor 记录为后续治理，不在本轮扩大修改范围。

## SaaS 成熟化阶段 D · 企业扩展与试点准备

2026-12-28 在阶段 C 提交 `8b657ff` 上实施，Phase D 保持未提交。本阶段只交付扩展契约、ADR、功能开关矩阵和真实试点验收清单，不实现 MFA、SCIM、LDAP/SAML、计量账单或 SCHEMA/DATASOURCE 适配器，也不新增 Flyway 迁移。

- 新增纯 Java `lucidx-identity-spi`，定义租户 IdP、MFA、SCIM、LDAP/SAML 的能力、端口、值对象和事件；issuer 拒绝凭据/查询/片段，身份引用与事件脱敏 issuer 和外部主体，MFA 证明携带租户/用户作用域并强制脱敏。
- 新增纯 Java `lucidx-metering-spi`，定义用量事件、配额决策和账单只读模型；金额使用 `BigDecimal`，不包含支付、订阅或发票能力。
- `TenantDescriptor` 增加模式与物理落点校验；新增 `IsolationStrategyRegistry`，ORM Starter 保持默认 ROW，并对重复或未实现策略失败关闭。
- 交付 [ADR 索引](../adr/README.md)、六份能力 ADR、[扩展开关矩阵](../ops/EXTENSIONS.md#阶段-d-企业扩展契约默认关闭) 和 [真实试点验收清单](../ops/PILOT_ACCEPTANCE.md)。
- 移除 System POM 中四个未使用的可选扩展编译依赖，使 R7“扩展独立加载”策略与实际依赖一致。

聚焦回归：身份契约 7/7、计量契约 4/4、隔离描述符/注册表/ORM 装配 15/15。最终独立评审发现 0 项 Critical、3 项 Important、2 项 Minor；3 项 Important 已通过 RED→GREEN 回归修复，2 项 Minor 记录延后。

| 本阶段本机执行的检查 | 实测结果 |
| --- | --- |
| `mvnw.cmd -B -ntp clean verify -Dlucidx.testcontainers=true` | 最终树全仓库构建通过；36 个模块全部 SUCCESS，集成模式 1330 项测试，0 失败、0 错误、0 跳过。 |
| `python .github/scripts/check_test_reports.py --mode integration --coverage --base HEAD` | 必需套件与覆盖率门禁通过；改动 Java 行覆盖率 90.7%，身份 SPI 89.5%，计量 SPI 88.4%，租户 SPI 91.9%。 |
| `mvnw.cmd -B -ntp -f .github/quality/pom.xml validate` | PMD 与 Checkstyle 通过，0 Checkstyle 违规。 |
| `python .github/scripts/check_build_policy.py --exercise-enforcer` | R6、R2、R4、R3 负向 Enforcer 场景通过。 |
| `python .github/scripts/check_secrets.py`、`check_secrets.py --staged`、`check_baseline.py`、`git diff --check` | 工作树扫描 1702 个文件零违规，暂存区扫描 1659 个文件零违规；基线与空白检查通过。 |
| `python -m unittest discover -s .github/scripts -p 'test_*.py'` | 180 项运行，177 项通过；3 项因本机缺少 `pwsh` 报环境错误，未修改测试或门禁。 |

Phase D 保持未提交；未推送、未创建分支、未合并。

## 阶段 6、7 和 9 · 本地发布演练

[候选快照与验收记录](release-2026-12-22.md)对应依赖更新后的工作区，包括最终候选回归、负载复测、
部署与恢复、交付包和独立复核边界。早期记录保留当时的测试数量和失败，不替代本轮证据。
客户试点、独立安全与许可证审查、正式签署及受保护的远端发布尚未完成。

## 公司 Java 规范核对

2026-12-21 的[静态核对与待回归清单](../standards/java-compliance-2026-12-21.md)记录本次增量。
MVC 字段保护已迁往 Jackson 3，历史验证结果仅适用于当时版本。见[改后回归](regression-2026-12-22.md)。真实客户验收仍待完成。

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
- 该阶段 Web Starter 暂用 Jackson 2 MVC 转换器对接字段保护模块。后续迁移需要重新验证真实 MVC 隐藏字段用例。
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

## 阶段 3　开通、文件、通知和示例资产

基线沿用阶段 2 全量绿色工作区，开工前再次执行基线、覆盖率与 diff 检查。本阶段变更包括 [System 应用服务](../../lucidx-services/lucidx-system/src/main/java/com/lucidx/system/app/service)、存储和通知 SPI 与 Starter、[lucidx-io](../../lucidx-common/lucidx-io)、[BFF](../../lucidx-services/lucidx-bff)、日志脱敏、[前端页面](../../lucidx-fe/src/views/system)、[隔离验证脚本](../../lucidx-deploy/scripts/run_local_stack.py)、Maven BOM、CI 与基线。逐文件清单见本地 `s3-workspace/files.txt`。

### 开通和授权

1. 新增 [V7 至 V10](../../lucidx-deploy/sql/migration) 和两份[可重复资源种子](../../lucidx-deploy/sql/seed)，不重写 V1 至 V6。企业数据使用 PostgreSQL ROW，开通记录归属发起操作的平台租户。默认不授予新资源。新建测试身份和验收产品包的脚本只用于临时库。
2. 开启 `TENANT_PROVISIONING_ENABLED=true`，保留 `NOTIFY_ENABLED=true`。在平台租户给非全局视图的操作员明确授权 `system:tenant:provision`、`system:tenant:create`、`system:tenant:assign-package` 和页面所需查询权限。原角色服务会展开目录授权，开通权限单列于隐藏根 3600，防止给租户管理或系统管理授权时隐式获得。仅选择真正需要的企业资源加入产品包。
3. `POST /bff/api/system/tenant/provision` 的 `Idempotency-Key` 为每次开通新建的 UUID。事务内取锁、核对操作人和请求证明，调用现有租户及产品包命令，再建立组织、部门、首位管理员、角色、欢迎消息和审计。失败回滚，同一请求可安全重试，改变正文或操作人须换键。浏览器丢失响应时保持表单和键，关闭或刷新页面后先查租户再重试。初始口令经安全渠道另行交付，禁止放入欢迎消息。
4. 真实库回归发现用户绑定角色原可写入其他租户的角色 ID。现在先在租户内锁定用户和所有目标角色，核对成功后再替换。存量环境应检查历史关联，单凭错误关联无法判定曾取得跨租户访问权。

### 存储、通知与导入导出

- System 默认 `STORAGE_ENABLED=false`。开发可启用 `STORAGE_PROVIDER=local` 和专用可写 `STORAGE_ROOT`，目录禁止非服务用户写入。生产启用时须用 `s3`，配置 HTTPS `STORAGE_ENDPOINT`、私有 `STORAGE_BUCKET`、`STORAGE_REGION`，外部注入 `STORAGE_ACCESS_KEY`、`STORAGE_SECRET_KEY`。仅允许 4 MiB 内的 UTF-8 文本、PNG 和 JPEG，图片至多 400 万像素，验证名称、类型和内容。服务端生成对象路径及摘要，文件按租户、操作权限、数据范围和所有者取交集。失败写入与删除通过持久化清理任务补偿，对象清理可能滞后于访问撤销。参考 [OWASP 文件上传建议](https://cheatsheetseries.owasp.org/cheatsheets/File_Upload_Cheat_Sheet.html) 和 [MinIO 客户端接口](https://minio-java.min.io/io/minio/MinioClient.html)。
- 站内消息按本人读取，收件箱和回执同事务。外部通道默认关闭。启用 `NOTIFY_SMTP_ENABLED` 时设置同前缀 `HOST/PORT/SENDER/USERNAME/PASSWORD`，要求 STARTTLS 并校验主机。启用 `NOTIFY_WEBHOOK_ENABLED` 时配置同前缀 `ENDPOINT/TOKEN`，使用固定 HTTPS 地址，不接受用户提供目标或重定向。接收方须按幂等键去重。
- 通知使用独立的 outbox、租约和回执，按 [PostgreSQL 锁语义](https://www.postgresql.org/docs/16/sql-select.html) 并发领取。明确未受理的暂时性故障从 5 秒起指数退避，`NOTIFY_MAX_ATTEMPTS` 默认 5。超时结果未知、外发租约过期或超过次数进入 `DEAD`，按投递 ID 和对端核对后再决定补发。[SMTP 超时可能导致重复投递](https://www.rfc-editor.org/rfc/rfc5321.html#section-6.1)，无法承诺远端恰好一次。
- `DEMO_ASSET_ENABLED=false`，开启试用前单独授权 100000 段资产资源。由[资产清单](../codegen/asset.json)生成 A 类文件，业务校验和导入导出按钮用 B 类扩展，授权种子经人工评审。导入首行 `code,name,quantity,enabled`，可追加 `email`。每批至多 500 行和 4 MiB，校验失败查看 `errors`，`inserted` 为 0。导出最多扫描 10000 条候选，取列表和导出两个操作的数据交集，隐藏字段省略、掩码值不可复原。CSV 危险前缀转义，表格软件重存 CSV 后可能重新解释公式，推荐 XLSX。参考 [Apache POI 流式处理](https://poi.apache.org/components/spreadsheet/how-to.html) 与 [CSV 公式注入](https://owasp.org/www-community/attacks/CSV_Injection)。
- 4 MiB 下载复现了原代理 256 KiB 聚合上限，提前落实阶段 5 的 BFF 响应流式转发。`BFF_MAX_RESPONSE_BYTES` 默认 16 MiB，范围 256 KiB 至 128 MiB。错误体另有限额，已知超限在响应前返回 502，未知长度一旦超限则终止流，下载端须丢弃不完整文件。取消订阅会中止下游，清除逐跳头和 Connection 指定的字段。日志即使显式开启正文记录也须屏蔽二进制与表格内容、幂等键和敏感头。参考 [WebClient 响应生命周期](https://docs.spring.io/spring-framework/reference/web/webflux-webclient/client-exchange.html)、[缓冲区释放](https://docs.spring.io/spring-framework/reference/core/databuffer-codec.html) 与 [RFC 9110](https://www.rfc-editor.org/rfc/rfc9110.html#section-7.6.1)。

回退前暂停新增开通和上传，排空并核对通知及文件清理队列，备份数据库和对象存储，撤回新增菜单、产品包与角色授权，关闭相应开关。先关开通再关通知，保留历史授权校验和脱敏修复。应用回退保留追加表和对象，不重置 Flyway 历史。恢复数据需配套恢复数据库和对象版本，先对账外发记录。

| 阶段 3 验证命令 | 实测结果 |
| --- | --- |
| `python .github/scripts/check_secrets.py`、`python -m unittest discover -s .github/scripts -p 'test_*.py'`、基线、构建策略、镜像 `-Plan` 和 `git diff --check` | 扫描 1174 文件零命中，62 项脚本测试通过。 |
| `mvn -B -ntp -T 4 -Punit-tests clean install`、`check_test_reports.py --mode unit` | 618 项，零跳过。 |
| `mvn -B -ntp -T 4 clean verify "-Dlucidx.testcontainers=true"`、`check_test_reports.py --mode integration --coverage` | 826 项，零跳过。相对 `083e9db` 和 `062677f` 改动行覆盖率 90.9%、91.3%。包含全新库、既有库升级、并发、拒绝、取消与补偿。 |
| `python .github/scripts/check_build_policy.py --exercise-enforcer`、`python -u lucidx-deploy/scripts/verify_production.py` | Enforcer 正反验证、密钥切换、缺少内部令牌的生产拒启均通过。 |
| `python -u .github/scripts/check_generated_artifacts.py --require-installed --standalone` | 28 个文件的生成、二次执行、漂移与所有权通过，独立副本 System 289、库存 12、契约 1。随后日志修复进入全量构建，并复跑 `--require-installed`。 |
| `lucidx-fe` 下 `npm.cmd run` 的 `type-check`、`lint`、`test:unit`、`format:check`、`build`、`test:e2e:fixtures` | 类型、静态、格式、生产构建通过，170 个单测，14 个浏览器夹具。 |
| `python -u lucidx-deploy/scripts/run_local_stack.py saas` 和 `stack` | SaaS 两项、整栈 11 项首轮通过，含真实提交后丢弃首次响应、欢迎消息、4 MiB 文件往返、跨租户拒绝、示例资产全流程与审计。方法鉴权、旧令牌、Redis 故障恢复探针通过。 |
| 本地 `python -u .tmp/verification/s3-workspace/providers.py <System 可执行 JAR>` | 通过本机临时 CA 和 TLS 1.3 对接 SMTP 测试端，确收一封。临时 MinIO 完成建桶、4 MiB 写读逐字节比对、删除、确认不存在、清桶。未使用真实外部账号或客户数据。 |

## 阶段 4 · 可选业务模块

沿用阶段 3 完整绿色构建并复核 Python、构建边界、覆盖率和工作树。开发阶段发现宿主重启后曾向已卸载模块签发权限，新增真实库回归复现后通过 `InstalledResources` 过滤令牌快照和旧令牌导航，数据库授权原样保留。Maven 聚合构建曾复制多余的 Spring 核心依赖，已限制复制范围并用离线装配检查拒绝重复版本与宿主覆盖。日志过滤和秘密扫描新增扩展头、报表字段、APISIX 环境引用与 Flowable 版本戳回归。

- 改动包括根、父与依赖 POM，`lucidx-extensions/lucidx-{extension-support,workflow,report,rule,integration}`，System 权限与导航查询，通知 SPI、分发器及日志过滤，生成器 SQL 预留检测，`lucidx-fe/src/api/{attachment,extensions,saas}.ts`、类型、四个页面和 Playwright，部署脚本、APISIX 固定路由、CI 和测试。精确文件列表见 `.tmp/verification/s4-workspace/files.txt`。
- 应用仍是四个核心服务。扩展默认关闭，使用同一个 System JAR 加载独立运行目录。按开关分别管理 V110000、V120000、V130000、V140000 系列，未修改核心历史脚本。授权与工作流表、渠道约束、配置、部署和回退详见 [扩展运维与审查清单](../ops/EXTENSIONS.md)。
- 能力边界为受控串行审批设计、台账列编排、无环数值规则与专用只读开放接口。特殊字体、供应商认证和生产 TLS 入口由部署环境提供。短信适配器使用回环模拟端验证，未向任何号码发送真实短信。未发布制品，也未改动任何在用数据库。

| 本阶段本机执行的检查 | 实测结果 |
| --- | --- |
| `python .github/scripts/check_secrets.py`、`python -m unittest discover -s .github/scripts -p 'test_*.py'`、`check_baseline.py`、`check_build_policy.py`、镜像 `-Plan`、`git diff --check` | 1300 个文件零命中，75 项脚本测试通过。 |
| `mvn -B -ntp -T 4 -Punit-tests clean install`、`check_test_reports.py --mode unit` | 680 项，零跳过。 |
| `mvn -B -ntp -T 4 clean verify "-Dlucidx.testcontainers=true"`、`check_test_reports.py --mode integration --coverage`、`check_build_policy.py --exercise-enforcer` | 900 项，零跳过，改动行覆盖率相对 `083e9db` 为 92.5%，相对 `062677f` 为 92.8%。报表测试排版修正后重跑该模块 15 项及两组覆盖率检查通过。 |
| `python -u .github/scripts/check_generated_artifacts.py --require-installed --standalone`、`python -u lucidx-deploy/scripts/verify_production.py` | 独立副本 System 290、库存 12、契约 1。28 个生成文件的幂等、漂移、所有权、密钥轮换和四服务缺少内部凭据拒启通过。 |
| 在 `lucidx-fe` 执行 `npm.cmd run` 的 `type-check`、`lint`、`test:unit`、`format:check`、`build`、`test:e2e:fixtures` | 186 项单测、14 条夹具，全部通过。 |
| `python -u lucidx-deploy/scripts/run_local_stack.py stack` | 默认核心链路 11 条全部通过，方法权限、版本撤权、Redis 不可用与恢复探针通过。 |
| `python -u lucidx-deploy/scripts/verify_extensions.py matrix`、`e2e` | 同库 9 次启动，首次不装表、四次单独开启、全部开启、关闭、移除、单独重新开启。两个字体环境各 4 条浏览器用例通过，含双人审批、XML 下载、敏感字段掩码和三种文档下载。 |
| `python -u lucidx-deploy/scripts/verify_extension_edge.py` | 隔离网络使用真实 APISIX 3.21、PostgreSQL 和打包 System，入口及上游均验证 TLS。缺签名 401，标签与绑定异常 403，正确请求 200，Cookie 401，换版后 403。测试凭据未命中两端日志。 |

## 阶段 5 · 2026-12-21 初测与 12 月 22 日复验

- 本阶段以阶段 4 全量验证结果和[优化前复测](benchmarks/pre-stage5.json)为起点。改动覆盖 ORM、Redis、审计、日志和 HTTP Starter，四服务，权限快照与 SQL 解析，OAuth2 和 BFF 会话，前端刷新与审计游标，部署配置、性能脚本、Maven Wrapper、CI 及[项目门禁](../../AGENTS.PROJECT.md)。用 `git show --stat` 查看对应提交的完整清单。
- [迁移说明](../../lucidx-deploy/sql/README.md)列出追加的 V11～V15。升级时先排空旧写入端，检查 API-Key 对账租约、审计死信和配置。按[安全切换说明](security.md)保留旧凭据失效窗口，V2 会话要求重新登录。应用回退须使用兼容版本，保留已应用的迁移和待投递记录，不回写旧会话，不清空 Redis。
- [配置、运行命令和指标](../../lucidx-deploy/perf/README.md)包含 Hikari 总预算、Redis 拓扑、HTTP 超时、独立监控口和压测方法。实际权限查询在 1 角色与 100 角色时均为 7、14、7 条 SQL，快照命中时分别为 2、2、2。Redis 单机、单哨兵和单主全槽 Cluster 验证了客户端兼容性，多节点故障切换仍待验证。
- 本轮执行 `.\mvnw.cmd -B -ntp -T 4 -Punit-tests clean install` 及 `.\mvnw.cmd -B -ntp -T 4 clean verify "-Dlucidx.testcontainers=true"`，单测模式 776 项、集成模式 1059 项，均零跳过。通过 88 项 Python 测试、Enforcer 负向场景、PMD 和分阶段 Checkstyle 门禁。独立代码生成验证 28 个文件，独立副本 System 335 项、库存服务 12 项、契约 1 项。生产配置拒启、签名密钥轮换、真实栈 11 条浏览器用例和权限、会话、追踪与故障恢复探针通过。前端类型、Lint、192 项单测、格式、构建、14 条夹具通过。
- [三轮 120 秒中间压测](benchmarks/stage5-interim.json)业务错误率均为零，列表尾延迟均未达标，部分轮次登录或会话也超限。沿用[原始基线](benchmarks/pre-optimization.json)，保留 10% 限制。发现 System 发件箱增长后，改为仅在满批时追加处理，每轮最多 3 批，每批 50 条独立提交。两个回归用例先失败，修复后审计相关 22 项和静态门禁通过。随后用 `.\mvnw.cmd -B -ntp -pl lucidx-services/lucidx-system clean verify "-Dlucidx.testcontainers=true"` 重跑 System 337 项。汇总各模块最新报告有 1061 项、零跳过，相对 `083e9db` 和 `062677f` 的改动行覆盖率均为 90.5%。以上浏览器和压测记录早于这次调度修复。
- 12 月 22 日[调度和积压复核](regression-2026-12-22.md)及[混合压测、限流、会话 JFR、慢读与断连、30 分钟持续负载](performance-2026-12-22.md)在本机隔离环境通过。保留早期失败、异构环境限制和原始基线。真实客户试点仍是独立的商业发布阻塞项。
