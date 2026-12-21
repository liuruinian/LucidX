# 分阶段实施记录

起点为 `083e9db`，基线修复分别对应 `41b077d`、`f9cb2f6`。每阶段的完整文件清单可用 `git show --stat <提交>` 查看。这里记录实际执行的验证，CI 配置和待执行项目不作为验收结果。当前商业发布判定为 **No-Go**。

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
