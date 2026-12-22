# 2026-12-22 本地隔离回归

本次针对 [Java 规范整改](../standards/java-compliance-2026-12-21.md) 和阶段 5 工作区。起始提交
`1e6570854548f6bb30fddf76932c6ab1f004963b`，增量覆盖率基点
`0744b92627ee5411723ea2d60366bfbafac6d57f`，包含全仓格式化和规范整改两次提交。
使用 Windows、JDK 21.0.10、Maven Wrapper、容器内 PostgreSQL 16 与 Redis 7.4、Chromium。
全部业务数据和凭据临时生成。没有访问客户系统。命令从[项目根目录](../../AGENTS.PROJECT.md)执行。

## 首轮失败与处理

- Jackson 3 对缺失的 `long` 和 `boolean` 在绑定阶段报错。三个 HTTP 用例此前省略了样例的必填序号，权限用例在进入领域构造器前就被拒绝。金额和时区样例补齐序号，单列缺失值和显式空值的 400 断言，同时检查权限快照在绑定和领域构造两个阶段都能拒绝残缺的全量授权。没有关闭全局空值检查。
- 自定义监控端点原先仍会触发默认凭据绑定。把退让条件移到整个自动配置，保留默认关闭、令牌长度、地址和端口校验。验证自定义端点构造器拒绝空凭据，默认端点检查独立凭据和关闭后停止监听。
- 新增监控用例曾误用 `AutoCloseable`，改用无网络的测试替身。调度用例的两个单字符循环变量在 Checkstyle 报错，已改为可读名称。下表仅记录修复后复跑的结果。

## 验证记录

| 执行范围 | 命令或入口 | 结果 |
| --- | --- | --- |
| 工程脚本和安全规则 | `python -m unittest discover -s .github/scripts -p "test_*.py"`，`check_baseline.py`，`check_build_policy.py --exercise-enforcer`，`check_secrets.py` 及 `--staged` | 95 个用例通过，含 HTTP 错误率、限流总数、审计对账和两代 Jackson 采样。模块依赖正反例通过。两次秘密检查各 1,398 个文件零命中 |
| 静态分析 | `.\mvnw.cmd -B -ntp -o -f .github/quality/pom.xml validate`，`git diff --check` | Checkstyle 14.5.0 和 PMD 7.17.0 通过，空白检查通过 |
| 后端单元和架构 | `.\mvnw.cmd -B -ntp -T 4 -Punit-tests clean install`，`check_test_reports.py --mode unit` | 805 个用例，零失败、零跳过 |
| 集成与覆盖率 | `.\mvnw.cmd -B -ntp -T 4 -fae clean verify "-Dlucidx.testcontainers=true"`，`check_test_reports.py --mode integration --coverage --base 0744b92627` | 222 份报告，1,090 个用例，零失败、零跳过。此数包含单元测试。改动行 87.9%，System 领域 88.8%，公共模块最低 70.4% |
| 生成器 | `python -u .github/scripts/check_generated_artifacts.py --require-installed --standalone` | 28 个文件通过生成、复跑、漂移和人工所有权检查。独立副本 System 344、库存服务 12、契约 1 个用例 |
| 前端 | 在 `lucidx-fe` 依次执行 `npm.cmd run` 搭配 `type-check`、`lint`、`test:unit`、`format:check`、`build` 和 `test:e2e:fixtures` | 全部通过。48 个测试文件、192 个单测、14 个 Chromium 夹具 |
| 四服务 | `python -u lucidx-deploy/scripts/verify_production.py` 和 `python -u lucidx-deploy/scripts/run_local_stack.py stack` | 四个生产配置缺少内部令牌时拒启，密钥重叠窗口校验通过。11 个浏览器用例通过，包含幂等开通、企业间文件隔离、资产、导入导出和审计。授权码单次使用、会话轮换、CSRF、方法鉴权、版本撤权、Redis 暂停及恢复、追踪和两路审计探针通过 |
| 扩展和外部适配 | `verify_extensions.py matrix`、`verify_extension_edge.py` 和本机隔离适配器检查 | 同库 9 次启动通过。临时 APISIX 与 System 双端 TLS 验证通过，缺少签名、越权标签、Cookie 和撤权被拒绝。使用临时 CA 和回环 SMTP 桩接收 1 封 TLS 1.3 测试邮件，临时 MinIO 完成 4 MiB 对象写入、字节比对、删除和确认不存在。SMTP 与 MinIO 使用此前保留在本机的 `.tmp/verification/s3-workspace/providers.py`，该辅助脚本不在源码交付范围 |
| Redis 拓扑 | `run_local_stack.py probes --redis` 依次指定 `single`、`sentinel` 和 `cluster` | 三组独立栈均通过授权、审计、追踪、撤权、故障及恢复检查。单哨兵和单主全槽只验证拓扑兼容，尚未证明多主节点故障切换 |
| 扩展浏览器 | `python -u lucidx-deploy/scripts/verify_extensions.py e2e`，分别使用默认字体和本机中文字体 | 两轮各 4 项通过，覆盖双人审批、掩码与文档下载、规则执行、开放接口授权和撤销。字体没有随制品分发 |

集成检查还包括全新库和升级库、分区、收据与正文原子提交、投递冲突及失败恢复。Auth 在共享 Redis 的两个独立生产配置应用上下文中互验签发的令牌，验证重启和密钥轮换窗口。该测试未进行跨机房故障演练。

## 调度和权限复核

- System 为审计收集、保留清理、通知、文件清理、API-Key 对账配置了 5 个固定延迟任务的共享池。`SystemHealthIntegrationTest` 用闩锁同时占住 4 个线程，在独立事务提交 151 条事件，由实际注册的定时任务消费。首轮最多 3 批、每批 50，第二轮继续消费。该用例耗时 5.438 秒，151 条正文和对应收据全部可查，待处理和死信为零。
- `AuditBackgroundTasksTest` 检查满批追赶、短批停止、第二批失败后保留前次确认数并在恢复后更新积压指标。真实库另测了并行收集、重复投递、正文写入失败和并发清理。监控线程数不能代替这些检查。增加第六个耗时触发器或改用异步提交时，需要重新评估调度容量和数据库总预算。
- `PolicySnapshotIntegrationTest` 在 1 个和 100 个角色两种情况下，授权、数据范围和字段策略分别执行 7、14、7 条 SQL。缓存命中各为 2 条。角色列表首页为一次窗口查询，超出末页仍返回总数，跨租户不可读。

## 性能复测中的补充回归

初次混合负载列表 p99 超标，额外开启采样后 System 的 1,150 个执行栈有 309 个经过 SQL 解析器。新用例先在原实现观测到同一模板解析 5 次。新增[租户 SQL 模板复用](../../lucidx-deploy/perf/README.md#租户-sql-解析与隔离)后，5 次调用只解析一次，仍分别处理平台视图、两个租户、显式豁免和无上下文拒绝。另比较原拦截器输出，使用可控时钟检查容量和过期，并在真实 PostgreSQL 上使用 4 个工作线程交替读取不同租户。System 首轮集成的顺序检查使用了旧实现名，更新第二个拦截器的确切类名，保留其余 3 个的名称、位置和全部读写断言。两处超长行已经换行。

上述变更后 ORM 32 项、System 344 项重新通过，合并其余模块的现有报告为 1,094 项，零跳过。改动行覆盖率 87.9%。后续登录诊断时，新增检查先发现按编码读取会额外开启事务，且没有鉴权列启动校验。补充了按 ID 和编码的结果一致、版本变更即时可见、空白编码、仅一次读取、排除联系人与绑定域名字段、列访问失败时拒绝就绪等检查。

登录修复后，System 347 项全部通过。再次按原始基点检查 31 个模块共 224 份 JUnit 报告，1,097 个用例中零失败、零错误、零跳过。改动行覆盖率 87.9%。脚本、Checkstyle、PMD 和空白检查复跑通过。后续压测见[阶段 5 本地性能复验](performance-2026-12-22.md)。

连接复用和会话字段调整后，BFF 101 项、System 348 项通过。再增加两个打包脚本加载用例，确认资源缺失时保留异常原因，并校验脚本摘要及初始化后读取次数。BFF 共 103 项通过，合并其他模块的最近一次报告为 1,102 项。新增的隔离压测检查先复现旧报告缺少 HTTP 错误率字段、异常值和空计数漏检，再核对固定原始文件摘要，保留对新报告的严格检查。9 项运行器用例全部通过。

这些结果仅适用于本地测试状态。公司基线中的测试框架版本和四处旧序列化兼容问题仍按[交接记录](../standards/java-compliance-2026-12-21.md#待处理的兼容问题)跟踪，没有获批例外。
